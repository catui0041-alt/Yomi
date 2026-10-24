package app.yomi.source.local

import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Extracts the images of a `.cbz`/`.zip` into a cache directory.
 *
 * Bounded on entries and bytes: a hostile or corrupt archive must not fill the
 * user's device, and the reader only ever gets images.
 */
internal object ArchiveExtractor {

    const val MAX_ENTRIES = 500
    const val MAX_BYTES = 400L * 1024 * 1024

    val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "avif")
    val ARCHIVE_EXTENSIONS = setOf("cbz", "zip")

    fun imagesIn(dir: File): List<File> =
        dir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.extension.lowercase() in IMAGE_EXTENSIONS }
            .sortedWith(compareBy(NaturalOrder) { file: File -> file.name })

    /** Extracts [archive] into [target], replacing stale contents. */
    fun extract(archive: File, target: File): List<File> =
        archive.inputStream().use { extract(it, target) }

    fun extract(input: InputStream, target: File): List<File> {
        target.deleteRecursively()
        target.mkdirs()

        var written = 0L
        var count = 0

        try {
            ZipInputStream(BufferedInputStream(input)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    if (entry.name.substringAfterLast('.', "").lowercase() !in IMAGE_EXTENSIONS) continue
                    if (count >= MAX_ENTRIES || written >= MAX_BYTES) break

                    val out = File(target, File(entry.name).name.substringAfterLast('/'))
                    out.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = zip.read(buffer)
                            if (read < 0) break
                            written += read
                            if (written > MAX_BYTES) break
                            output.write(buffer, 0, read)
                        }
                    }
                    if (written > MAX_BYTES) break
                    count++
                }
            }
        } catch (e: Exception) {
            target.deleteRecursively()
            return emptyList()
        }

        return imagesIn(target)
    }
}
