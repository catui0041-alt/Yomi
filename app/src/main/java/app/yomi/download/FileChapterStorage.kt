package app.yomi.download

import java.io.File
import java.security.MessageDigest

/**
 * Downloads on disk, one directory per chapter.
 *
 * Layout: `downloads/<mangaId>/<sha256(chapterUrl)>/` holding pages named by
 * their index plus a `total` marker. The URL is hashed rather than used as a
 * name because chapter URLs carry query strings, slashes and sometimes Arabic
 * text, and a filesystem must not be asked to guess which of those are safe.
 *
 * A page is written to a `.part` file and renamed, so a killed process leaves
 * either nothing or a complete page — never a half image that the reader would
 * show as corrupt.
 */
class FileChapterStorage(private val root: File) : ChapterStorage {

    override fun freeBytes(): Long = root.usableSpace

    override suspend fun storedPages(
        mangaId: Long,
        chapterUrl: String,
        total: Int,
    ): Set<Int> = (0 until total).filterTo(mutableSetOf()) { pageFile(mangaId, chapterUrl, it).length() > 0L }

    override suspend fun writePage(
        mangaId: Long,
        chapterUrl: String,
        index: Int,
        bytes: ByteArray,
    ) {
        val target = pageFile(mangaId, chapterUrl, index)
        val directory = target.parentFile ?: error("no chapter directory")
        directory.mkdirs()
        val partial = File(directory, "${target.name}.part")
        partial.outputStream().use { it.write(bytes) }
        if (!partial.renameTo(target)) {
            // A rename can fail across some filesystems; write directly rather
            // than leave the page missing.
            target.outputStream().use { it.write(bytes) }
            partial.delete()
        }
    }

    override suspend fun markTotal(mangaId: Long, chapterUrl: String, total: Int) {
        val marker = markerFile(mangaId, chapterUrl)
        marker.parentFile?.mkdirs()
        marker.writeText(total.toString())
    }

    /**
     * Page locations when the chapter is complete, or null when it is not.
     * Returning null for a partial chapter is the point: a reader that opened it
     * would hit a missing page halfway, which is worse than going online.
     */
    fun localPages(mangaId: Long, chapterUrl: String): List<String>? {
        val total = recordedTotal(mangaId, chapterUrl) ?: return null
        val pages = (0 until total).map { pageFile(mangaId, chapterUrl, it) }
        if (pages.any { it.length() <= 0L }) return null
        return pages.map { fileUrl(it) }
    }

    /** Cheap check for a badge: the marker exists and the last page landed. */
    fun isComplete(mangaId: Long, chapterUrl: String): Boolean {
        val total = recordedTotal(mangaId, chapterUrl) ?: return false
        return pageFile(mangaId, chapterUrl, total - 1).length() > 0L
    }

    /**
     * Which of [chapterUrls] are complete on disk.
     *
     * Takes the list rather than walking directories: the folder name is a hash
     * of the URL, so a hash cannot be reversed back into a chapter. Called off
     * the main thread — it stats two files per chapter.
     */
    fun completedChapters(mangaId: Long, chapterUrls: List<String>): Set<String> =
        chapterUrls.filterTo(mutableSetOf()) { isComplete(mangaId, it) }

    /** Pages currently stored, whether or not the chapter finished. */
    fun storedCount(mangaId: Long, chapterUrl: String): Int {
        val directory = chapterDirectory(mangaId, chapterUrl)
        return directory.listFiles()?.count { it.isFile && it.name.toIntOrNull() != null } ?: 0
    }

    fun bytesUsed(mangaId: Long): Long =
        File(root, mangaId.toString()).walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    /** Removes one chapter. Reading progress lives in the database, not here. */
    fun remove(mangaId: Long, chapterUrl: String): Boolean =
        chapterDirectory(mangaId, chapterUrl).deleteRecursively()

    private fun recordedTotal(mangaId: Long, chapterUrl: String): Int? {
        val marker = markerFile(mangaId, chapterUrl)
        if (!marker.isFile) return null
        val total = marker.readText().trim().toIntOrNull() ?: return null
        return total.takeIf { it > 0 }
    }

    private fun fileUrl(file: File): String = "file://${file.absolutePath}"

    private fun markerFile(mangaId: Long, chapterUrl: String): File =
        File(chapterDirectory(mangaId, chapterUrl), "total")

    private fun pageFile(mangaId: Long, chapterUrl: String, index: Int): File =
        File(chapterDirectory(mangaId, chapterUrl), index.toString())

    private fun chapterDirectory(mangaId: Long, chapterUrl: String): File =
        File(File(root, mangaId.toString()), chapterKey(chapterUrl))

    private fun chapterKey(chapterUrl: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(chapterUrl.toByteArray())
        return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
    }
}
