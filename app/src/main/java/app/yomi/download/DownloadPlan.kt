package app.yomi.download

/**
 * Where one chapter download is in its life.
 *
 * A paused task keeps its place in the queue; a failed one is retried by asking
 * for it again, not by moving it to the front. The order the reader chose is the
 * order the queue keeps.
 */
enum class DownloadState { Queued, Running, Paused, Done, Failed }

/**
 * One chapter waiting on (or inside) the downloader.
 *
 * Deliberately free of Room and Android types: the queue is policy, and policy
 * is testable on the JVM without a device, a network, or a database.
 */
data class DownloadTask(
    val mangaId: Long,
    val chapterUrl: String,
    val state: DownloadState = DownloadState.Queued,
    /** Pages confirmed on disk. A resumed task continues after this count. */
    val pagesStored: Int = 0,
)

/**
 * Defaults live beside the policy so two screens cannot invent different numbers.
 */
object DownloadBudget {
    /**
     * Two at a time: a phone on mobile data should not fan out to eight hosts,
     * and a source that throttles per connection gains nothing from more.
     */
    const val CONCURRENCY = 2

    /** Leave this much free so a download can never fill the device. */
    const val RESERVE_BYTES = 200L * 1024 * 1024
}

/**
 * The tasks a scheduler may start now: queued, in the order given, and never
 * more than the concurrency budget allows.
 *
 * Running tasks count against the budget, so calling this twice without waiting
 * for the first batch cannot start the same work twice.
 */
fun nextDownloads(
    tasks: List<DownloadTask>,
    limit: Int = DownloadBudget.CONCURRENCY,
): List<DownloadTask> {
    if (limit <= 0) return emptyList()
    val room = limit - tasks.count { it.state == DownloadState.Running }
    if (room <= 0) return emptyList()
    return tasks.asSequence()
        .filter { it.state == DownloadState.Queued }
        .take(room)
        .toList()
}

/**
 * True only when the download fits and still leaves [reserveBytes] free.
 *
 * A negative size is a refusal, not a pass: an unknown size must not be treated
 * as "small enough", because that is how a full disk is discovered at 99%.
 */
fun spaceAllows(
    freeBytes: Long,
    requiredBytes: Long,
    reserveBytes: Long = DownloadBudget.RESERVE_BYTES,
): Boolean = requiredBytes >= 0 && freeBytes - requiredBytes >= reserveBytes

/**
 * Page indices still missing for a task, so a resume never re-fetches a page it
 * already stored. A chapter with no pages has nothing missing.
 */
fun missingPages(total: Int, stored: Set<Int>): List<Int> =
    if (total <= 0) emptyList() else (0 until total).filterNot { it in stored }

/**
 * How many chapters fit in the free space given an average chapter size, so the
 * UI can refuse "download everything" honestly instead of failing halfway.
 *
 * The answer is a floor: a half chapter is not a chapter.
 */
fun chaptersThatFit(
    freeBytes: Long,
    averageChapterBytes: Long,
    reserveBytes: Long = DownloadBudget.RESERVE_BYTES,
): Int {
    if (averageChapterBytes <= 0) return 0
    val usable = freeBytes - reserveBytes
    if (usable <= 0) return 0
    return (usable / averageChapterBytes).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}
