package app.yomi.source.local

import android.content.Context
import android.net.Uri
import app.yomi.source.SChapter
import app.yomi.source.SManga
import app.yomi.source.SPage
import app.yomi.source.Source
import java.io.File
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A shelf on this device: every sub-folder is a title, every archive or image
 * folder inside it is a chapter.
 *
 * Where it lives: `Android/data/app.yomi/files/shelf`. That path is app-private
 * (no storage permission, nothing else can write to it), and any file manager can
 * still drop files into it over USB. Reading arbitrary folders through SAF is a
 * later feature, not a v0 promise.
 *
 * Archives are extracted into the cache, never in place: opening a chapter must
 * never modify the user's files.
 */
class LocalSource(private val context: Context) : Source {

    override val id: String = ID
    override val name: String = "Local shelf"
    override val language: String = "local"

    /** Absolute path, for the empty state that tells the user where to put files. */
    fun shelfPath(): String = shelf().absolutePath

    override suspend fun popular(page: Int): List<SManga> = withContext(Dispatchers.IO) {
        shelf().listFiles()
            .orEmpty()
            .filter { it.isDirectory }
            .sortedBy { it.name.lowercase() }
            .map { dir ->
                SManga(
                    url = dir.name,
                    title = dir.name,
                    coverUrl = coverOf(dir)?.let { Uri.fromFile(it).toString() },
                )
            }
    }

    override suspend fun search(query: String, page: Int): List<SManga> =
        popular(page).filter { it.title.contains(query, ignoreCase = true) }

    override suspend fun chapters(manga: SManga): List<SChapter> = withContext(Dispatchers.IO) {
        val dir = File(shelf(), manga.url)
        if (!dir.isDirectory) return@withContext emptyList()

        dir.listFiles()
            .orEmpty()
            .filter { it.isChapter() }
            .sortedBy { it.name.lowercase() }
            .mapIndexed { index, entry ->
                SChapter(
                    // The chapter carries its title folder, so pages() can resolve it
                    // without a second lookup or a mutable field.
                    url = "${manga.url}/${entry.name}",
                    name = entry.nameWithoutExtension,
                    number = (index + 1).toFloat(),
                )
            }
    }

    override suspend fun pages(chapter: SChapter): List<SPage> = withContext(Dispatchers.IO) {
        val entry = File(shelf(), chapter.url)
        val files = when {
            entry.isDirectory -> imagesIn(entry)
            entry.isArchive() -> extract(entry)
            else -> emptyList()
        }
        files.mapIndexed { index, file -> SPage(index = index, url = Uri.fromFile(file).toString()) }
    }

    private fun shelf(): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "shelf").apply { if (!exists()) mkdirs() }
    }

    private fun coverOf(dir: File): File? = imagesIn(dir).firstOrNull()

    private fun imagesIn(dir: File): List<File> =
        dir.listFiles()
            .orEmpty()
            .filter { it.isFile && it.extension.lowercase() in IMAGE_EXTENSIONS }
            .sortedBy { it.name.lowercase() }

    private fun File.isArchive(): Boolean = extension.lowercase() in ARCHIVE_EXTENSIONS

    private fun File.isChapter(): Boolean = isDirectory || isArchive()

    /**
     * Extracts an archive once into the cache and reuses it afterwards. Bounded on
     * both entries and bytes: a hostile or corrupt zip must not fill the device.
     */
    private fun extract(archive: File): List<File> {
        val target = File(context.cacheDir, "shelf/${archive.nameWithoutExtension}-${archive.length()}")
        if (target.isDirectory) {
            val cached = imagesIn(target)
            if (cached.isNotEmpty()) return cached
        }
        target.deleteRecursively()
        target.mkdirs()

        return try {
            ZipFile(archive).use { zip ->
                var written = 0L
                var count = 0
                zip.entries().asSequence()
                    .filter { !it.isDirectory && it.name.substringAfterLast('.', "").lowercase() in IMAGE_EXTENSIONS }
                    .take(MAX_ENTRIES)
                    .forEach { entry ->
                        if (written >= MAX_BYTES) return@forEach
                        val out = File(target, File(entry.name).name.substringAfterLast('/'))
                        zip.getInputStream(entry).use { input ->
                            out.outputStream().use { output -> written += input.copyTo(output) }
                        }
                        count++
                    }
                if (count == 0) emptyList() else imagesIn(target)
            }
        } catch (e: Exception) {
            target.deleteRecursively()
            emptyList()
        }
    }

    companion object {
        const val ID = "local"

        private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "avif")
        private val ARCHIVE_EXTENSIONS = setOf("cbz", "zip")

        /** A single archive cannot contribute more than this to the reader. */
        private const val MAX_ENTRIES = 500
        private const val MAX_BYTES = 400L * 1024 * 1024
    }
}
