package app.yomi.download

import kotlinx.coroutines.CancellationException

/**
 * Fetches one page's bytes.
 *
 * An interface, not a class, so the engine can be tested against a fake with no
 * network, and so a future offline or preloaded source can be plugged in without
 * touching the download logic.
 */
fun interface PageFetcher {
    suspend fun fetch(url: String): ByteArray
}

/**
 * Where downloaded pages live.
 *
 * The filesystem is the index: a page is stored when its file exists and is not
 * empty, and a chapter is complete when its page count marker says so and every
 * page below it is present. That makes the store rebuildable — deleting the
 * marker loses no reading progress, only the knowledge that a chapter finished.
 */
interface ChapterStorage {
    /** Page indices already on disk for this chapter. */
    suspend fun storedPages(mangaId: Long, chapterUrl: String, total: Int): Set<Int>

    suspend fun writePage(mangaId: Long, chapterUrl: String, index: Int, bytes: ByteArray)

    /** Records the final page count, which is what makes a chapter "downloaded". */
    suspend fun markTotal(mangaId: Long, chapterUrl: String, total: Int)

    /** Bytes free on the volume that holds downloads. */
    fun freeBytes(): Long
}

/** What one chapter download ended as. Every case carries what it managed to store. */
sealed interface DownloadResult {
    /** The chapter is complete on disk. */
    data class Stored(val pages: Int) : DownloadResult

    /** Some pages are on disk and the rest are not. Retrying continues from there. */
    data class Partial(val stored: Int, val total: Int, val reason: String) : DownloadResult

    /** The page fit nowhere, so nothing more was written. */
    data class NoSpace(val stored: Int, val total: Int) : DownloadResult
}

/**
 * Writes one chapter, page by page, resuming whatever is already on disk.
 *
 * Deliberately sequential: one chapter never opens several connections to the
 * same host. Concurrency belongs to the queue across chapters, where
 * [nextDownloads] decides how many run at once.
 *
 * Every exit path reports how many pages are stored, so a retry after a dropped
 * connection continues instead of starting over.
 */
class DownloadEngine(
    private val fetcher: PageFetcher,
    private val storage: ChapterStorage,
    private val reserveBytes: Long = DownloadBudget.RESERVE_BYTES,
) {

    suspend fun runChapter(
        mangaId: Long,
        chapterUrl: String,
        pageUrls: List<String>,
        onProgress: (stored: Int, total: Int) -> Unit = { _, _ -> },
    ): DownloadResult {
        val total = pageUrls.size
        if (total == 0) return DownloadResult.Partial(0, 0, "no pages")

        val stored = storage.storedPages(mangaId, chapterUrl, total)
        var written = stored.size
        val missing = missingPages(total, stored)
        if (missing.isEmpty()) {
            storage.markTotal(mangaId, chapterUrl, total)
            onProgress(total, total)
            return DownloadResult.Stored(total)
        }

        onProgress(written, total)
        for (index in missing) {
            val bytes = try {
                fetcher.fetch(pageUrls[index])
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                return DownloadResult.Partial(written, total, error.message ?: "page failed")
            }

            // A source that answered with HTML, an empty body or a broken file
            // must not leave a page on disk that the reader would try to show.
            if (!PageImageValidator.isValidPage(bytes)) {
                return DownloadResult.Partial(written, total, "invalid image")
            }

            // Checked per page rather than per chapter: a chapter of 200 scans
            // can be larger than the free space it was queued against.
            if (!spaceAllows(storage.freeBytes(), bytes.size.toLong(), reserveBytes)) {
                return DownloadResult.NoSpace(written, total)
            }

            try {
                storage.writePage(mangaId, chapterUrl, index, bytes)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                return DownloadResult.Partial(written, total, error.message ?: "write failed")
            }

            written++
            onProgress(written, total)
        }

        storage.markTotal(mangaId, chapterUrl, total)
        return DownloadResult.Stored(total)
    }
}
