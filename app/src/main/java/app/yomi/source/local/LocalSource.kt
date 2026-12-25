package app.yomi.source.local

import android.content.Context
import android.net.Uri
import android.util.Log
import app.yomi.source.SChapter
import app.yomi.source.SManga
import app.yomi.source.SPage
import app.yomi.source.Source
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A shelf on this device. Two backends, one contract:
 *
 * - the app-private folder (`Android/data/app.yomi/files/shelf`), always available;
 * - a folder the user picked with the system picker, read in place through SAF.
 *
 * Where it lives is a user decision, so [ShelfLocation] owns it and this class
 * merely asks. Nothing is copied into the app when a folder is chosen; archives
 * are cached only while being read.
 */
class LocalSource(
    private val context: Context,
    private val location: ShelfLocation,
) : Source {

    private val saf = SafShelf(context)

    override val id: String = ID
    override val name: String = "Local shelf"
    override val language: String = "local"

    /** A human label for the current location, never a raw tree URI. */
    fun shelfPath(): String {
        val selected = location.tree.value ?: return shelf().absolutePath
        return runCatching { saf.label(saf.tree(selected)) }
            .getOrElse { "Selected folder (access lost)" }
    }

    fun usingChosenFolder(): Boolean = location.tree.value != null

    private fun treeUri(): Uri? = location.tree.value?.let { saf.tree(it) }

    override suspend fun popular(page: Int): List<SManga> = withContext(Dispatchers.IO) {
        val tree = treeUri()
        if (tree != null) saf.titles(tree) else privateTitles()
    }

    override suspend fun search(query: String, page: Int): List<SManga> =
        popular(page).filter { it.title.contains(query, ignoreCase = true) }

    /** SAF listings carry no cover; ask for it only when a title is saved. */
    override suspend fun details(manga: SManga): SManga = withContext(Dispatchers.IO) {
        val tree = treeUri() ?: return@withContext manga
        if (!manga.coverUrl.isNullOrBlank()) {
            manga
        } else {
            manga.copy(coverUrl = saf.cover(tree, manga.url))
        }
    }

    override suspend fun chapters(manga: SManga): List<SChapter> = withContext(Dispatchers.IO) {
        val tree = treeUri()
        if (tree != null) {
            saf.chapters(tree, manga)
        } else {
            privateChapters(File(shelf(), manga.url))
        }
    }

    override suspend fun pages(chapter: SChapter): List<SPage> = withContext(Dispatchers.IO) {
        val tree = treeUri()
        if (tree != null) {
            saf.pages(tree, chapter)
        } else {
            privatePages(File(shelf(), chapter.url), chapter.url)
        }
    }

    private fun privateTitles(): List<SManga> =
        shelf().listFiles()
            .orEmpty()
            .filter { it.isDirectory }
            .sortedWith(compareBy(NaturalOrder) { file: File -> file.name })
            .map { dir ->
                SManga(
                    url = dir.name,
                    title = dir.name,
                    coverUrl = ArchiveExtractor.imagesIn(dir).firstOrNull()
                        ?.let { Uri.fromFile(it).toString() },
                )
            }

    private fun privateChapters(dir: File): List<SChapter> {
        if (!dir.isDirectory) return emptyList()

        return dir.listFiles()
            .orEmpty()
            .filter { it.isChapter() }
            .sortedWith(compareBy(NaturalOrder) { file: File -> file.name })
            .mapIndexed { index, entry ->
                SChapter(
                    // The chapter carries its title folder, so pages() can resolve it
                    // without a second lookup or a mutable field.
                    url = "${dir.name}/${entry.name}",
                    name = if (entry.isDirectory) entry.name else entry.nameWithoutExtension,
                    number = (index + 1).toFloat(),
                )
            }
    }

    private fun privatePages(entry: File, identity: String): List<SPage> {
        val files = when {
            entry.isDirectory -> ArchiveExtractor.imagesIn(entry)
            entry.isArchive() -> extractArchive(entry, identity)
            else -> emptyList()
        }
        return files.mapIndexed { index, file ->
            SPage(index = index, url = Uri.fromFile(file).toString())
        }
    }

    private fun shelf(): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "shelf").apply { if (!exists()) mkdirs() }
    }

    private fun File.isArchive(): Boolean =
        extension.lowercase() in ArchiveExtractor.ARCHIVE_EXTENSIONS

    private fun File.isChapter(): Boolean = isDirectory || isArchive()

    /**
     * Extracts an archive once into the cache and reuses it afterwards. The key
     * covers the shelf-relative chapter path (title folder + archive name), size
     * and modification time, so same-named archives in different titles never
     * share pages and a changed archive is extracted again.
     */
    private fun extractArchive(archive: File, identity: String): List<File> {
        val key = ArchiveExtractor.cacheKey(
            scope = "shelf",
            path = identity,
            size = archive.length(),
            lastModified = archive.lastModified(),
        )
        val target = File(context.cacheDir, "shelf/$key")
        if (target.isDirectory) {
            val cached = ArchiveExtractor.imagesIn(target)
            if (cached.isNotEmpty()) {
                ArchiveExtractor.warningIn(target)?.let {
                    Log.w(TAG, "Using truncated cached extraction for $identity: $it")
                }
                return cached
            }
        }

        val result = ArchiveExtractor.extractDetailed(archive, target)
        if (result.failed) {
            Log.w(TAG, "Could not extract ${archive.name} ($identity): ${result.reason}")
        } else if (result.truncated) {
            Log.w(
                TAG,
                "Extraction of ${archive.name} ($identity) truncated: ${result.reason}; " +
                    "${result.images} image(s), ${result.bytesWritten} bytes",
            )
        }
        return result.files
    }

    companion object {
        const val ID = "local"
        private const val TAG = "LocalSource"
    }
}
