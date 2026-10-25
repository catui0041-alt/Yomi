package app.yomi.source

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope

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
 * Searches every installed source concurrently, first page only.
 *
 * The order of [sources] is preserved so the screen does not reshuffle between
 * two runs. A source that repeats the same URL is shown once; an entry with no
 * URL is dropped, because it cannot be opened or saved.
 *
 * Cancellation is rethrown rather than recorded as a source failure. Treating
 * it as a failure would keep a closed screen's requests alive and report a
 * fake error; rethrowing lets the caller's coroutine stop for real.
 */
suspend fun searchAllSources(
    sources: List<Source>,
    query: String,
): List<SourceSearchOutcome> {
    val trimmed = query.trim()
    if (trimmed.isEmpty() || sources.isEmpty()) return emptyList()
    return supervisorScope {
        sources.map { source ->
            async {
                try {
                    SourceSearchOutcome(
                        sourceId = source.id,
                        sourceName = source.name,
                        mangas = source.search(trimmed)
                            .filter { it.url.isNotBlank() }
                            .distinctBy { it.url },
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    SourceSearchOutcome(
                        sourceId = source.id,
                        sourceName = source.name,
                        failure = error,
                    )
                }
            }
        }.awaitAll()
    }
}
