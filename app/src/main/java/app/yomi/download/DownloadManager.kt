package app.yomi.download

import app.yomi.data.ChapterEntity
import app.yomi.data.MangaEntity
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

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
    /** Chapters the reader stopped; they keep their place until resumed. */
    val paused: List<QueuedChapter> = emptyList(),
    /** Chapters being fetched right now, with the text needed to draw them. */
    val active: Map<String, QueuedChapter> = emptyMap(),
    val progress: Map<String, Pair<Int, Int>> = emptyMap(),
    val failures: Map<String, String> = emptyMap(),
    /** The full entry for each failure, so retry works without asking the database. */
    val failedEntries: Map<String, QueuedChapter> = emptyMap(),
) {
    val isIdle: Boolean get() = pending.isEmpty() && active.isEmpty() && paused.isEmpty()
}

/** A key that survives a trip through a text file and back. */
fun downloadKey(mangaId: Long, chapterUrl: String): String = "$mangaId\u0000$chapterUrl"

private const val PAUSED_MARK = "paused"
private const val QUEUE_JSON_VERSION = 1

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
 * The queue is written as an atomic JSON file, and only when the waiting,
 * paused or active set changes — progress updates every page and must not
 * rewrite a file each time. Active entries are persisted too, so work that was
 * running when the app died is re-added as pending on the next launch.
 *
 * A failed or cancelled chapter keeps its pages, so retrying continues from them.
 */
class DownloadManager(
    private val downloader: ChapterDownloader,
    private val queueFile: File,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {

    private val _state = MutableStateFlow(
        loadQueue().let { saved ->
            DownloadQueueState(pending = saved.first, paused = saved.second)
        },
    )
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
                addAll(current.paused.map { downloadKey(it.mangaId, it.chapterUrl) })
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
                val freshKeys = fresh.mapTo(HashSet()) { downloadKey(it.mangaId, it.chapterUrl) }
                current.copy(
                    pending = current.pending + fresh,
                    failures = current.failures - freshKeys,
                    failedEntries = current.failedEntries - freshKeys,
                )
            }
        }
        if (added) pump()
    }

    /** Stops a chapter: queued, paused and running ones all leave the queue. */
    fun cancel(mangaId: Long, chapterUrl: String) {
        val key = downloadKey(mangaId, chapterUrl)
        jobs.remove(key)?.cancel()
        update { current ->
            current.copy(
                pending = current.pending.filterNot { downloadKey(it.mangaId, it.chapterUrl) == key },
                paused = current.paused.filterNot { downloadKey(it.mangaId, it.chapterUrl) == key },
                active = current.active - key,
                progress = current.progress - key,
                failures = current.failures - key,
                failedEntries = current.failedEntries - key,
            )
        }
        // A cancelled runner frees a slot; fill it instead of waiting for the
        // next user action to wake the queue.
        pump()
    }

    /**
     * Stops a chapter without forgetting it. Stored pages stay on disk, so
     * resuming later continues from where the download stopped.
     */
    fun pause(mangaId: Long, chapterUrl: String) {
        val key = downloadKey(mangaId, chapterUrl)
        jobs.remove(key)?.cancel()
        update { current ->
            val entry = current.active[key]
                ?: current.pending.firstOrNull { downloadKey(it.mangaId, it.chapterUrl) == key }
                ?: return@update current
            current.copy(
                pending = current.pending.filterNot { downloadKey(it.mangaId, it.chapterUrl) == key },
                paused = current.paused.filterNot { downloadKey(it.mangaId, it.chapterUrl) == key } + entry,
                active = current.active - key,
                progress = current.progress - key,
                failures = current.failures - key,
                failedEntries = current.failedEntries - key,
            )
        }
        pump()
    }

    /** Puts a paused chapter back at the end of the waiting list. */
    fun resume(mangaId: Long, chapterUrl: String) {
        val key = downloadKey(mangaId, chapterUrl)
        var moved = false
        update { current ->
            val entry = current.paused.firstOrNull { downloadKey(it.mangaId, it.chapterUrl) == key }
                ?: return@update current
            moved = true
            current.copy(
                paused = current.paused.filterNot { downloadKey(it.mangaId, it.chapterUrl) == key },
                pending = current.pending + entry,
                failures = current.failures - key,
                failedEntries = current.failedEntries - key,
            )
        }
        if (moved) pump()
    }

    /** Re-queues a failed chapter; stored pages make it continue, not restart. */
    fun retry(mangaId: Long, chapterUrl: String): Boolean {
        val key = downloadKey(mangaId, chapterUrl)
        var moved = false
        update { current ->
            val entry = current.failedEntries[key] ?: return@update current
            moved = true
            current.copy(
                failures = current.failures - key,
                failedEntries = current.failedEntries - key,
                pending = current.pending + entry,
            )
        }
        if (moved) pump()
        return moved
    }

    fun clearFailures() {
        update { it.copy(failures = emptyMap(), failedEntries = emptyMap()) }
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
            // Assign before starting: a pause or cancel that lands while the
            // claim is being persisted must find the job and stop it.
            val job = scope.launch(start = CoroutineStart.LAZY) { run(entry, key) }
            jobs[key] = job
            if (key in _state.value.active) {
                job.start()
            } else {
                jobs.remove(key, job)
                job.cancel()
            }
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
            val failedEntries = if (reason == null) {
                latest.failedEntries - key
            } else {
                latest.failedEntries + (key to entry)
            }
            latest.copy(
                active = latest.active - key,
                progress = latest.progress - key,
                failures = failures,
                failedEntries = failedEntries,
            )
        }
        jobs.remove(key)
        pump()
    }

    private fun update(transform: (DownloadQueueState) -> DownloadQueueState) {
        var queueChanged = false
        _state.update { current ->
            val next = transform(current)
            // Progress-only updates leave the file alone; membership or order
            // changes in any of the three queue lists are persisted.
            queueChanged = next.pending != current.pending ||
                next.paused != current.paused ||
                next.active != current.active
            next
        }
        if (queueChanged) saveQueue()
    }

    /**
     * Reads the JSON queue, falling back to the legacy tab-separated file when
     * no valid JSON is present. Active entries are re-added as pending, and
     * duplicate keys are dropped, preserving first-seen order.
     */
    private fun loadQueue(): Pair<List<QueuedChapter>, List<QueuedChapter>> {
        tempQueueFile().delete()
        if (!queueFile.isFile) return emptyList<QueuedChapter>() to emptyList()
        val text = runCatching { queueFile.readText() }.getOrNull()
            ?: return emptyList<QueuedChapter>() to emptyList()
        return parseQueueJson(text) ?: parseLegacyQueue(text)
    }

    private fun parseQueueJson(text: String): Pair<List<QueuedChapter>, List<QueuedChapter>>? {
        val root = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        val version = (root["version"] as? JsonPrimitive)?.content?.toIntOrNull() ?: return null
        if (version != QUEUE_JSON_VERSION) return null

        fun readList(name: String): List<QueuedChapter>? {
            val element = root[name] ?: return emptyList()
            val array = element as? JsonArray ?: return null
            return array.mapNotNull(::parseQueuedChapter)
        }

        val pending = readList("pending") ?: return null
        val paused = readList("paused") ?: return null
        val active = readList("active") ?: return null

        val seen = HashSet<String>()
        val mergedPending = ArrayList<QueuedChapter>()
        for (entry in pending + active) {
            if (seen.add(downloadKey(entry.mangaId, entry.chapterUrl))) mergedPending += entry
        }
        val uniquePaused = paused.filter { seen.add(downloadKey(it.mangaId, it.chapterUrl)) }
        return mergedPending to uniquePaused
    }

    private fun parseQueuedChapter(element: JsonElement): QueuedChapter? {
        val obj = element as? JsonObject ?: return null
        return QueuedChapter(
            mangaId = obj.stringOrNull("mangaId")?.toLongOrNull() ?: return null,
            sourceId = obj.stringOrNull("sourceId") ?: return null,
            chapterUrl = obj.stringOrNull("chapterUrl") ?: return null,
            mangaTitle = obj.stringOrNull("mangaTitle") ?: return null,
            chapterName = obj.stringOrNull("chapterName") ?: return null,
        )
    }

    private fun JsonObject.stringOrNull(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content

    /**
     * One line per chapter, tab separated; a sixth column marks a paused entry.
     * A malformed line is dropped rather than crashing the app on the next launch.
     */
    private fun parseLegacyQueue(text: String): Pair<List<QueuedChapter>, List<QueuedChapter>> {
        val pending = mutableListOf<QueuedChapter>()
        val paused = mutableListOf<QueuedChapter>()
        val seen = HashSet<String>()
        text.lineSequence().forEach { line ->
            val parts = line.split('\t')
            if (parts.size < 5) return@forEach
            val mangaId = parts[0].toLongOrNull() ?: return@forEach
            val entry = QueuedChapter(
                mangaId = mangaId,
                sourceId = parts[1],
                chapterUrl = parts[2],
                mangaTitle = parts[3],
                chapterName = parts[4],
            )
            if (!seen.add(downloadKey(entry.mangaId, entry.chapterUrl))) return@forEach
            if (parts.getOrNull(5) == PAUSED_MARK) paused += entry else pending += entry
        }
        return pending to paused
    }

    private fun saveQueue() = synchronized(queueLock) {
        // Read under the lock: the last writer then persists the last state
        // instead of an older pending list it captured before a newer change.
        val state = _state.value
        val json = queueJson(state).toString()
        val target = queueFile.absoluteFile
        val temp = tempQueueFile()
        runCatching {
            target.parentFile?.mkdirs()
            FileOutputStream(temp).use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
                out.flush()
                runCatching { out.fd.sync() }
            }
            // Same-directory rename replaces the old file atomically; if it
            // fails the previous queue is left untouched.
            if (!temp.renameTo(target)) throw IOException("Could not replace ${target.name}")
        }.onFailure {
            runCatching { temp.delete() }
        }
    }

    private fun tempQueueFile(): File {
        val target = queueFile.absoluteFile
        return File(target.parentFile ?: File("."), target.name + ".tmp")
    }

    private fun queueJson(state: DownloadQueueState): JsonObject = buildJsonObject {
        put("version", QUEUE_JSON_VERSION)
        put("pending", buildJsonArray { state.pending.forEach { add(entryJson(it)) } })
        put("paused", buildJsonArray { state.paused.forEach { add(entryJson(it)) } })
        put("active", buildJsonArray { state.active.values.forEach { add(entryJson(it)) } })
    }

    private fun entryJson(entry: QueuedChapter): JsonObject = buildJsonObject {
        put("mangaId", entry.mangaId)
        put("sourceId", entry.sourceId)
        put("chapterUrl", entry.chapterUrl)
        put("mangaTitle", entry.mangaTitle)
        put("chapterName", entry.chapterName)
    }
}
