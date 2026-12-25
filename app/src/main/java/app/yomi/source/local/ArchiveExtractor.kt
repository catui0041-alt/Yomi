package app.yomi.source.local

import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Extracts the images of a `.cbz`/`.zip` into a cache directory.
 *
 * Bounded on entries and bytes: a hostile or corrupt archive must not fill the
 * user's device, and the reader only ever gets images. Extraction reports what
 * happened ([ArchiveExtraction]) instead of silently returning a partial set.
 */
internal object ArchiveExtractor {

    const val MAX_ENTRIES = 500
    const val MAX_BYTES = 400L * 1024 * 1024

    val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "avif")
    val ARCHIVE_EXTENSIONS = setOf("cbz", "zip")

    const val REASON_ENTRY_LIMIT = "entry-limit"
    const val REASON_BYTE_LIMIT = "byte-limit"
    const val REASON_CORRUPT = "corrupt-archive"
    const val REASON_TARGET = "target-unwritable"

    private const val WARNING_FILE = ".extraction-warning"

    /** Outcome of one extraction. [reason] is set when truncated or failed. */
    data class ArchiveExtraction(
        val files: List<File>,
        val entries: Int,
        val images: Int,
        val bytesWritten: Long,
        val truncated: Boolean,
        val reason: String? = null,
        val failed: Boolean = false,
    )

    /**
     * Stable, collision-resistant cache key: SHA-256 over length-prefixed UTF-8
     * fields, so concatenation ambiguities cannot collide. [path] must be a
     * shelf-relative identity, never an absolute cache path.
     */
    fun cacheKey(scope: String, path: String, size: Long, lastModified: Long = 0L): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.putField("yomi-archive-v1")
        digest.putField(scope)
        digest.putField(path)
        digest.update(ByteBuffer.allocate(8).putLong(size).array())
        digest.update(ByteBuffer.allocate(8).putLong(lastModified).array())
        return digest.digest().joinToString("") { byte ->
            (byte.toInt() and 0xff).toString(16).padStart(2, '0')
        }
    }

    fun imagesIn(dir: File): List<File> =
        dir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.extension.lowercase() in IMAGE_EXTENSIONS }
            .sortedWith(compareBy(NaturalOrder) { file: File -> file.name })

    /** Warning recorded for a truncated cached extraction, if any. */
    fun warningIn(dir: File): String? {
        val marker = File(dir, WARNING_FILE)
        if (!marker.isFile) return null
        return runCatching { marker.readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    /** Extracts [archive] into [target], replacing stale contents. */
    fun extract(archive: File, target: File): List<File> =
        extractDetailed(archive, target).files

    fun extract(input: InputStream, target: File): List<File> =
        extractDetailed(input, target).files

    fun extractDetailed(
        archive: File,
        target: File,
        maxEntries: Int = MAX_ENTRIES,
        maxBytes: Long = MAX_BYTES,
    ): ArchiveExtraction =
        archive.inputStream().use { extractDetailed(it, target, maxEntries, maxBytes) }

    fun extractDetailed(
        input: InputStream,
        target: File,
        maxEntries: Int = MAX_ENTRIES,
        maxBytes: Long = MAX_BYTES,
    ): ArchiveExtraction {
        target.deleteRecursively()
        if (!target.mkdirs() && !target.isDirectory) {
            return ArchiveExtraction(
                files = emptyList(),
                entries = 0,
                images = 0,
                bytesWritten = 0,
                truncated = false,
                reason = REASON_TARGET,
                failed = true,
            )
        }

        var entries = 0
        var images = 0
        var written = 0L
        var truncated = false
        var reason: String? = null

        try {
            val buffered = BufferedInputStream(input)
            buffered.mark(4)
            val header = ByteArray(4)
            val headerRead = buffered.read(header)
            buffered.reset()
            val zipSignature = headerRead == 4 && (
                (header[0].toInt() == 0x50 && header[1].toInt() == 0x4b &&
                    ((header[2].toInt() == 0x03 && header[3].toInt() == 0x04) ||
                        (header[2].toInt() == 0x05 && header[3].toInt() == 0x06)))
                )
            if (!zipSignature) {
                target.deleteRecursively()
                return ArchiveExtraction(
                    files = emptyList(),
                    entries = 0,
                    images = 0,
                    bytesWritten = 0,
                    truncated = false,
                    reason = REASON_CORRUPT,
                    failed = true,
                )
            }
            ZipInputStream(buffered).use { zip ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    entries++

                    val base = safeBaseName(entry.name) ?: continue
                    if (base.substringAfterLast('.', "").lowercase() !in IMAGE_EXTENSIONS) continue

                    if (images >= maxEntries) {
                        truncated = true
                        reason = REASON_ENTRY_LIMIT
                        break
                    }
                    if (written >= maxBytes) {
                        truncated = true
                        reason = REASON_BYTE_LIMIT
                        break
                    }

                    // An index prefix keeps same-named images from nested folders
                    // distinct and preserves archive order.
                    val out = File(target, String.format(Locale.US, "%05d-%s", images, base))
                    var incomplete = false
                    out.outputStream().use { output ->
                        while (true) {
                            val read = zip.read(buffer)
                            if (read < 0) break
                            if (read == 0) continue
                            if (written + read > maxBytes) {
                                incomplete = true
                                truncated = true
                                reason = REASON_BYTE_LIMIT
                                break
                            }
                            output.write(buffer, 0, read)
                            written += read
                        }
                    }
                    if (incomplete) {
                        // Never keep a partially written image.
                        out.delete()
                        break
                    }
                    images++
                }
            }
        } catch (e: Exception) {
            target.deleteRecursively()
            return ArchiveExtraction(
                files = emptyList(),
                entries = entries,
                images = 0,
                bytesWritten = 0,
                truncated = false,
                reason = REASON_CORRUPT,
                failed = true,
            )
        }

        val files = imagesIn(target)
        if (truncated) writeWarning(target, reason)
        return ArchiveExtraction(
            files = files,
            entries = entries,
            images = images,
            bytesWritten = written,
            truncated = truncated,
            reason = reason,
        )
    }

    /** Entry paths are flattened to a safe basename; traversal never escapes [target]. */
    private fun safeBaseName(entryName: String): String? {
        val base = entryName.replace('\\', '/').substringAfterLast('/')
        if (base.isEmpty() || base == "." || base == "..") return null
        if (base.length > 128 || base.contains('\u0000')) return null
        return base
    }

    private fun writeWarning(target: File, reason: String?) {
        runCatching { File(target, WARNING_FILE).writeText(reason ?: "truncated") }
    }

    private fun MessageDigest.putField(value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        update(ByteBuffer.allocate(4).putInt(bytes.size).array())
        update(bytes)
    }
}
