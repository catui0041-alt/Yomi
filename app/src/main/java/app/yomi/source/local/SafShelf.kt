package app.yomi.source.local

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Log
import app.yomi.source.SChapter
import app.yomi.source.SManga
import app.yomi.source.SPage
import java.io.File

/**
 * Reads a folder the user picked through the system picker, without copying the
 * library into the app.
 *
 * Titles are sub-folders, chapters are sub-folders or archives, pages are image
 * documents. Document ids are opaque and stable for a given provider, so they are
 * the right thing to persist as a manga/chapter URL.
 */
internal class SafShelf(private val context: Context) {

    private val resolver: ContentResolver get() = context.contentResolver

    /** Validates the persisted grant before any read. */
    fun tree(uriString: String): Uri {
        val uri = Uri.parse(uriString)
        val granted = resolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission
        }
        check(granted) {
            "Folder access was revoked. Choose the shelf folder again in More."
        }
        return uri
    }

    fun label(tree: Uri): String =
        node(tree, DocumentsContract.getTreeDocumentId(tree))?.name ?: "Selected folder"

    fun titles(tree: Uri): List<SManga> {
        val folders = children(tree, DocumentsContract.getTreeDocumentId(tree))
            .filter { it.isDir }
            .sortedWith(compareBy(NaturalOrder) { node: Node -> node.name })

        return folders.mapIndexed { index, folder ->
            SManga(
                url = folder.id,
                title = folder.name,
                // A cover query per folder is not free; stop after the first screenful.
                coverUrl = if (index < COVER_LOOKUPS) cover(tree, folder) else null,
            )
        }
    }

    fun cover(tree: Uri, mangaUrl: String): String? =
        node(tree, mangaUrl)?.let { cover(tree, it) }

    private fun cover(tree: Uri, folder: Node): String? =
        children(tree, folder.id)
            .filter { it.isImage }
            .minWithOrNull(compareBy(NaturalOrder) { node: Node -> node.name })
            ?.let { documentUri(tree, it.id).toString() }

    fun chapters(tree: Uri, manga: SManga): List<SChapter> =
        children(tree, manga.url)
            .filter { it.isDir || it.isArchive }
            .sortedWith(compareBy(NaturalOrder) { node: Node -> node.name })
            .mapIndexed { index, node ->
                SChapter(
                    url = node.id,
                    name = if (node.isDir) node.name else node.name.substringBeforeLast('.'),
                    number = (index + 1).toFloat(),
                )
            }

    fun pages(tree: Uri, chapter: SChapter): List<SPage> {
        val node = node(tree, chapter.url)
            ?: error("This chapter is no longer in the selected folder.")

        val uris = when {
            node.isDir -> children(tree, node.id)
                .filter { it.isImage }
                .sortedWith(compareBy(NaturalOrder) { node: Node -> node.name })
                .map { documentUri(tree, it.id) }

            node.isArchive -> extracted(tree, node)
            else -> emptyList()
        }
        return uris.mapIndexed { index, uri -> SPage(index = index, url = uri.toString()) }
    }

    private fun extracted(tree: Uri, node: Node): List<Uri> {
        // Tree, document id, display name, size and mtime together identify the
        // archive; hashing them avoids hashCode collisions and stale reuse.
        val key = ArchiveExtractor.cacheKey(
            scope = "saf",
            path = "$tree|${node.id}|${node.name}",
            size = node.size,
            lastModified = node.lastModified,
        )
        val target = File(context.cacheDir, "saf/$key")
        if (target.isDirectory) {
            val cached = ArchiveExtractor.imagesIn(target)
            if (cached.isNotEmpty()) {
                ArchiveExtractor.warningIn(target)?.let {
                    Log.w(TAG, "Using truncated cached extraction for ${node.name}: $it")
                }
                return cached.map(Uri::fromFile)
            }
        }

        val archive = copyArchive(tree, node, key)
        val result = ArchiveExtractor.extractDetailed(archive, target)
        if (result.failed) {
            Log.w(TAG, "Could not extract ${node.name}: ${result.reason}")
        } else if (result.truncated) {
            Log.w(
                TAG,
                "Extraction of ${node.name} truncated: ${result.reason}; " +
                    "${result.images} image(s), ${result.bytesWritten} bytes",
            )
        }
        return result.files.map(Uri::fromFile)
    }

    private fun copyArchive(tree: Uri, node: Node, key: String): File {
        val target = File(context.cacheDir, "saf-archive/$key.zip")
        if (target.isFile && node.size > 0 && target.length() == node.size) return target

        target.parentFile?.mkdirs()
        target.delete()

        val input = resolver.openInputStream(documentUri(tree, node.id))
            ?: error("The archive could not be opened.")

        try {
            input.use { source ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > ArchiveExtractor.MAX_BYTES) {
                            error("The archive is larger than 400 MB.")
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        return target
    }

    private fun node(tree: Uri, documentId: String): Node? {
        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, documentId)
        resolver.query(uri, PROJECTION, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            return Node(
                id = cursor.getString(cursor.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)),
                name = cursor.getString(cursor.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)),
                mime = cursor.getString(cursor.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE)),
                size = cursor.getLong(cursor.getColumnIndexOrThrow(Document.COLUMN_SIZE)),
                lastModified = cursor.longOrZero(Document.COLUMN_LAST_MODIFIED),
            )
        }
        return null
    }

    private fun children(tree: Uri, parentDocumentId: String): List<Node> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentDocumentId)
        val cursor = resolver.query(uri, PROJECTION, null, null, null)
            ?: error("The selected folder could not be read.")

        return cursor.use {
            buildList {
                while (it.moveToNext()) {
                    add(
                        Node(
                            id = it.getString(it.getColumnIndexOrThrow(Document.COLUMN_DOCUMENT_ID)),
                            name = it.getString(it.getColumnIndexOrThrow(Document.COLUMN_DISPLAY_NAME)),
                            mime = it.getString(it.getColumnIndexOrThrow(Document.COLUMN_MIME_TYPE)),
                            size = it.getLong(it.getColumnIndexOrThrow(Document.COLUMN_SIZE)),
                            lastModified = it.longOrZero(Document.COLUMN_LAST_MODIFIED),
                        ),
                    )
                }
            }
        }
    }

    private fun documentUri(tree: Uri, documentId: String): Uri =
        DocumentsContract.buildDocumentUriUsingTree(tree, documentId)

    /** Providers may omit COLUMN_LAST_MODIFIED; a missing column or null reads as 0. */
    private fun Cursor.longOrZero(column: String): Long {
        val index = getColumnIndex(column)
        if (index < 0 || isNull(index)) return 0L
        return runCatching { getLong(index) }.getOrDefault(0L)
    }

    private class Node(
        val id: String,
        val name: String,
        val mime: String,
        val size: Long,
        val lastModified: Long,
    ) {
        val isDir: Boolean get() = mime == Document.MIME_TYPE_DIR

        val isImage: Boolean
            get() = name.substringAfterLast('.', "").lowercase() in ArchiveExtractor.IMAGE_EXTENSIONS

        val isArchive: Boolean
            get() = name.substringAfterLast('.', "").lowercase() in ArchiveExtractor.ARCHIVE_EXTENSIONS
    }

    private companion object {
        const val COVER_LOOKUPS = 40
        const val TAG = "SafShelf"

        val PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )
    }
}
