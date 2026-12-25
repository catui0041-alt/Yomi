package app.yomi.source

import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What one source returned for a global search.
 *
 * A failure stays next to the source that caused it instead of being thrown,
 * because one unreachable extension must not hide the titles every other
 * source found. [mangas] is empty when [failure] is set, and [failure] is null
 * when the source answered.
 */
data class SourceSearchOutcome(
    val sourceId: String,
    val sourceName: String,
    val mangas: List<SManga> = emptyList(),
    val failure: Throwable? = null,
) {
    val answered: Boolean get() = failure == null
}

/**
 * Caps for one global search.
 *
 * [maxConcurrent] bounds how many [Source.search] calls may run at once, so a
 * user with hundreds of extensions cannot exhaust the dispatcher. [timeoutMs]
 * bounds each individual source; a slow source fails on its own instead of
 * holding the whole search open.
 */
data class GlobalSearchLimits(
    val maxConcurrent: Int = 16,
    val timeoutMs: Long = 20_000L,
) {
    init {
        require(maxConcurrent > 0) { "maxConcurrent must be positive" }
        require(timeoutMs > 0L) { "timeoutMs must be positive" }
    }
}

/**
 * Monotonic token identifying the newest search a screen wants displayed.
 *
 * The counter lives outside the coroutine doing the work: a new request calls
 * [begin] before its predecessor is cancelled, so any late batch from the old
 * search sees [isCurrent] return false and is dropped.
 */
class SearchGeneration {
    private val latest = AtomicLong(0L)

    fun begin(): Long = latest.incrementAndGet()

    fun isCurrent(token: Long): Boolean = token != 0L && latest.get() == token
}

/** Recorded on a source that did not finish within its own timeout. */
class SourceSearchTimeoutException(val timeoutMs: Long) :
    Exception("Source search timed out after $timeoutMs ms")

/**
 * Searches every installed source concurrently, first page only.
 *
 * The order of [sources] is preserved so the screen does not reshuffle between
 * two runs. A source that repeats the same URL is shown once; an entry with no
 * URL is dropped, because it cannot be opened or saved.
 *
 * Concurrency is bounded by [GlobalSearchLimits.maxConcurrent] and each source
 * by [GlobalSearchLimits.timeoutMs]. A timed-out or throwing source becomes a
 * [SourceSearchOutcome] failure without cancelling its siblings.
 *
 * Cancellation of the caller is rethrown so a closed screen stops its work. An
 * extension that throws [CancellationException] on its own is recorded against
 * that source only, provided the surrounding search is still active.
 */
suspend fun searchAllSources(
    sources: List<Source>,
    query: String,
    limits: GlobalSearchLimits = GlobalSearchLimits(),
): List<SourceSearchOutcome> {
    val trimmed = query.trim()
    if (trimmed.isEmpty() || sources.isEmpty()) return emptyList()
    val gate = Semaphore(limits.maxConcurrent)
    return supervisorScope {
        sources.map { source ->
            async {
                searchOne(source, trimmed, limits, gate)
            }
        }.awaitAll()
    }
}

/**
 * Same search as [searchAllSources], but emitted in batches as sources answer.
 *
 * Workers only write to an internal channel; the flow builder is the single
 * consumer and emits batches whose outcomes are strictly in [sources] order.
 * Later sources that finish early wait in a small buffer until every earlier
 * source has answered, so the UI can append each batch without reordering.
 * The collector still runs on one coroutine and is the only writer of UI state.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun searchAllSourcesFlow(
    sources: List<Source>,
    query: String,
    limits: GlobalSearchLimits = GlobalSearchLimits(),
): Flow<List<SourceSearchOutcome>> = flow {
    val trimmed = query.trim()
    if (trimmed.isEmpty() || sources.isEmpty()) return@flow
    val gate = Semaphore(limits.maxConcurrent)
    val completed = Channel<IndexedValue<SourceSearchOutcome>>(Channel.UNLIMITED)
    coroutineScope {
        val workers = sources.mapIndexed { index, source ->
            launch {
                val outcome = searchOne(source, trimmed, limits, gate)
                completed.send(IndexedValue(index, outcome))
            }
        }
        launch {
            try {
                workers.joinAll()
            } finally {
                completed.close()
            }
        }

        val pending = HashMap<Int, SourceSearchOutcome>()
        var next = 0
        for (item in completed) {
            pending[item.index] = item.value
            while (true) {
                val extra = completed.tryReceive().getOrNull() ?: break
                pending[extra.index] = extra.value
            }
            val batch = ArrayList<SourceSearchOutcome>()
            while (true) {
                val ready = pending.remove(next) ?: break
                batch += ready
                next += 1
            }
            if (batch.isNotEmpty()) emit(batch)
        }
    }
}

private suspend fun searchOne(
    source: Source,
    query: String,
    limits: GlobalSearchLimits,
    gate: Semaphore,
): SourceSearchOutcome = gate.withPermit {
    try {
        val found = withTimeoutOrNull(limits.timeoutMs) { source.search(query) }
        if (found == null) {
            SourceSearchOutcome(
                sourceId = source.id,
                sourceName = source.name,
                failure = SourceSearchTimeoutException(limits.timeoutMs),
            )
        } else {
            SourceSearchOutcome(
                sourceId = source.id,
                sourceName = source.name,
                mangas = found
                    .filter { it.url.isNotBlank() }
                    .distinctBy { it.url },
            )
        }
    } catch (cancelled: CancellationException) {
        // Tell the two apart: the caller's cancellation must stop the whole
        // search, while a cancellation raised inside one extension is just that
        // extension failing. ensureActive throws in the first case.
        coroutineContext.ensureActive()
        SourceSearchOutcome(
            sourceId = source.id,
            sourceName = source.name,
            failure = cancelled,
        )
    } catch (error: Throwable) {
        SourceSearchOutcome(
            sourceId = source.id,
            sourceName = source.name,
            failure = error,
        )
    }
}
