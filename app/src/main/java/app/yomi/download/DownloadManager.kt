package app.yomi.download

import app.yomi.data.ChapterEntity
import app.yomi.data.MangaEntity
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * One chapter waiting in the queue, with enough text to be drawn without asking
 * the database again — including after a restart, when the queue is reloaded
 * from disk and no screen is open yet.
 */
data class QueuedChapter(
    val mangaId: Long,
    val sourceId: String,
    val chapterUrl: String,
    val mangaTitle: String,
    val chapterName: String,
)

/** What the downloads screen renders. */
data class DownloadQueueState(
    val pending: List<QueuedChapter> = emptyList(),
    /** Chapters being fetched right now, with the text needed to draw them. */
    val active: Map<String, QueuedChapter> = emptyMap(),
    val progress: Map<String, Pair<Int, Int>> = emptyMap(),
    val failures: Map<String, String> = emptyMap(),
) {
    val isIdle: Boolean get() = pending.isEmpty() && active.isEmpty()
}

/** A key that survives a trip through a text file and back. */
fun downloadKey(mangaId: Long, chapterUrl: String): String = "$mangaId\u0000$chapterUrl"

private const val KEY_SEPARATOR = '\u0000'

/**
 * Stable marker for "the phone is full", so the screen can say it in the
 * reader's language instead of showing an exception message.
 */
const val NO_SPACE_REASON = "no_space"

/** Lets the manager be tested without a network, a source, or a database. */
fun interface ChapterDownloader {
    suspend fun download(
        manga: MangaEntity,
        chapter: ChapterEntity,
        onProgress: (stored: Int, total: Int) -> Unit,
    ): DownloadResult
}

/**
 * The queue behind "download this chapter".
 *
 * Concurrency is not decided here: [nextDownloads] picks the batch, and running
 * chapters are fed back into it, so the limit is enforced by tested policy
 * rather than by a counter in the UI layer.
 *
 * The queue is written to a plain text file, and only when the waiting list
 * changes — progress updates every page and must not rewrite a file each time.
 * Losing the queue costs a re-tap; a text file cannot fail a schema migration.
 *
 * A failed or cancelled chapter keeps its pages, so retrying continues from them.
 */
class DownloadManager(
    private val downloader: ChapterDownloader,
    private val queueFile: File,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    private val _state = MutableStateFlow(DownloadQueueState(pending = loadQueue()))
    val state: StateFlow<DownloadQueueState> = _state.asStateFlow()

    /** Written from the caller's thread and from every running download. */
    private val jobs = ConcurrentHashMap<String, Job>()

    /** Serialises queue-file writes so a slow writer cannot resurrect old work. */
    private val queueLock = Any()

    init {
        pump()
    }

    fun enqueue(manga: MangaEntity, chapters: List<ChapterEntity>) {
        if (chapters.isEmpty()) return
        var added = false
        update { current ->
            val known = buildSet {
                addAll(current.pending.map { downloadKey(it.mangaId, it.chapterUrl) })
                addAll(current.active.keys)
            }
            val fresh = chapters
                .filter { downloadKey(manga.id, it.url) !in known }
                .map { chapter ->
                    QueuedChapter(
                        mangaId = manga.id,
                        sourceId = manga.sourceId,
                        chapterUrl = chapter.url,
                        mangaTitle = manga.title,
                        chapterName = chapter.name,
                    )
                }
            if (fresh.isEmpty()) {
                current
            } else {
                added = true
                current.copy(pending = current.pending + fresh)
            }
        }
        if (added) pump()
    }

    /** Stops a chapter: queued ones leave the queue, running ones are cancelled. */
    fun cancel(mangaId: Long, chapterUrl: String) {
        val key = downloadKey(mangaId, chapterUrl)
        jobs.remove(key)?.cancel()
        update { current ->
            current.copy(
                pending = current.pending.filterNot { downloadKey(it.mangaId, it.chapterUrl) == key },
                active = current.active - key,
                progress = current.progress - key,
                failures = current.failures - key,
            )
        }
        // A cancelled runner frees a slot; fill it instead of waiting for the
        // next user action to wake the queue.
        pump()
    }

    fun clearFailures() {
        update { it.copy(failures = emptyMap()) }
    }

    private fun pump() {
        while (true) {
            val current = _state.value
            val running = current.active.values.map {
                DownloadTask(it.mangaId, it.chapterUrl, DownloadState.Running)
            }
            val waiting = current.pending.map {
                DownloadTask(it.mangaId, it.chapterUrl, DownloadState.Queued)
            }
            val entry = nextDownloads(running + waiting, DownloadBudget.CONCURRENCY)
                .firstNotNullOfOrNull { task ->
                    current.pending.firstOrNull {
                        it.mangaId == task.mangaId && it.chapterUrl == task.chapterUrl
                    }
                } ?: return
            val key = downloadKey(entry.mangaId, entry.chapterUrl)
            var claimed = false
            // Claim and publish in one atomic turn. Two runners that finish at
            // the same moment must not both start the same waiting chapter, and
            // neither may remove the other's active entry.
            update { latest ->
                if (latest.pending.none { it == entry } || key in latest.active) {
                    latest
                } else {
                    claimed = true
                    latest.copy(
                        pending = latest.pending - entry,
                        active = latest.active + (key to entry),
                        progress = latest.progress + (key to (0 to 0)),
                    )
                }
            }
            if (!claimed) continue
            jobs[key] = scope.launch { run(entry, key) }
        }
    }

    private suspend fun run(entry: QueuedChapter, key: String) {
        // Only the id, the source and the title are read by the downloader; the
        // rest is a placeholder because the real row already exists in Room.
        val manga = MangaEntity(
            id = entry.mangaId,
            sourceId = entry.sourceId,
            url = entry.chapterUrl,
            title = entry.mangaTitle,
            coverUrl = null,
            author = null,
            description = null,
        )
        val chapter = ChapterEntity(
            mangaId = entry.mangaId,
            url = entry.chapterUrl,
            name = entry.chapterName,
            number = 0f,
        )

        val result = try {
            downloader.download(manga, chapter) { stored, total ->
                update { latest ->
                    latest.copy(progress = latest.progress + (key to (stored to total)))
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            DownloadResult.Partial(0, 0, error.message ?: "download failed")
        }

        val reason = when (result) {
            is DownloadResult.Partial -> result.reason
            is DownloadResult.NoSpace -> NO_SPACE_REASON
            is DownloadResult.Stored -> null
        }
        // Computed from the latest state inside the update, not from a snapshot:
        // another chapter finishing concurrently would otherwise be restored to
        // active by this write and the queue would never look idle again.
        update { latest ->
            val failures = if (reason == null) {
                latest.failures - key
            } else {
                latest.failures + (key to reason)
            }
            latest.copy(
                active = latest.active - key,
                progress = latest.progress - key,
                failures = failures,
            )
        }
        jobs.remove(key)
        pump()
    }

    private fun update(transform: (DownloadQueueState) -> DownloadQueueState) {
        var pendingChanged = false
        _state.update { current ->
            val next = transform(current)
            if (next.pending != current.pending) pendingChanged = true
            next
        }
        if (pendingChanged) saveQueue()
    }

    /**
     * One line per chapter, tab separated. A malformed line is dropped rather
     * than crashing the app on the next launch.
     */
    private fun loadQueue(): List<QueuedChapter> {
        if (!queueFile.isFile) return emptyList()
        return queueFile.readLines().mapNotNull { line ->
            val parts = line.split('\t')
            if (parts.size < 5) return@mapNotNull null
            val mangaId = parts[0].toLongOrNull() ?: return@mapNotNull null
            QueuedChapter(
                mangaId = mangaId,
                sourceId = parts[1],
                chapterUrl = parts[2],
                mangaTitle = parts[3],
                chapterName = parts[4],
            )
        }
    }

    private fun saveQueue() = synchronized(queueLock) {
        // Read under the lock: the last writer then persists the last state
        // instead of an older pending list it captured before a newer change.
        val pending = _state.value.pending
        runCatching {
            queueFile.parentFile?.mkdirs()
            queueFile.writeText(
                pending.joinToString(separator = "\n") { entry ->
                    listOf(
                        entry.mangaId.toString(),
                        entry.sourceId,
                        entry.chapterUrl,
                        entry.mangaTitle,
                        entry.chapterName,
                    ).joinToString(separator = "\t")
                },
            )
        }
    }
}
