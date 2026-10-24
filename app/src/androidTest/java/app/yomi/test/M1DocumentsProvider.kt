package app.yomi.test

import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Color
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import java.io.File
import java.io.FileNotFoundException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Original fixtures generated on the CI emulator, served through Android's real SAF. */
class M1DocumentsProvider : DocumentsProvider() {

    private data class Entry(
        val id: String,
        val parent: String?,
        val name: String,
        val mime: String = Document.MIME_TYPE_DIR,
        val file: File? = null,
    )

    private lateinit var entries: List<Entry>

    override fun onCreate(): Boolean {
        val folder = File(requireNotNull(context).filesDir, "m1-documents").apply { mkdirs() }
        val pages = listOf(Color.rgb(45, 140, 85), Color.rgb(45, 90, 180), Color.rgb(190, 90, 45))
            .mapIndexed { index, color ->
                File(folder, "${index + 1}.png").also { file ->
                    val bitmap = Bitmap.createBitmap(120, 240, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(color)
                    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bitmap.recycle()
                }
            }
        val archive = File(folder, "chapter.cbz")
        ZipOutputStream(archive.outputStream()).use { zip ->
            pages.forEachIndexed { index, page ->
                zip.putNextEntry(ZipEntry("${index + 1}.png"))
                page.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        val backup = File(folder, "backup.json").apply {
            writeText(
                """
                {"app":"Yomi","format":1,"createdAt":1000,"titles":[
                  {"sourceId":"local","url":"m1-restored","title":"M1 restored ١٢",
                   "inLibrary":true,"addedAt":100,"lastReadAt":500,"chapters":[
                    {"url":"m1-restored/2","name":"الفصل ٢","number":2,
                     "read":true,"lastPageRead":2,"totalPages":3,"lastReadAt":500},
                    {"url":"m1-restored/10","name":"Chapter 10","number":10,"read":false}
                   ]}
                ]}
                """.trimIndent(),
            )
        }
        entries = listOf(
            Entry("root", null, "Yomi test files"),
            Entry("shelf", "root", "M1 shelf"),
            Entry("title", "shelf", "M1 title ١٢"),
            Entry("chapter", "title", "الفصل ٢"),
            Entry("archive", "title", "الفصل 10.cbz", "application/zip", archive),
            Entry("cover", "title", "cover.png", "image/png", pages.first()),
            Entry("backup", "root", "M1 backup.json", "application/json", backup),
        ) + pages.mapIndexed { index, file ->
            Entry("page-${index + 1}", "chapter", "${index + 1}.png", "image/png", file)
        }
        return true
    }

    override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(
        projection ?: arrayOf(Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_FLAGS),
    ).apply {
        addRow(columnNames.map { column ->
            when (column) {
                Root.COLUMN_ROOT_ID -> "m1"
                Root.COLUMN_DOCUMENT_ID -> "root"
                Root.COLUMN_TITLE -> "Yomi test files"
                Root.COLUMN_FLAGS -> Root.FLAG_LOCAL_ONLY or Root.FLAG_SUPPORTS_IS_CHILD
                Root.COLUMN_MIME_TYPES -> "*/*"
                else -> null
            }
        }.toTypedArray<Any?>())
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor =
        cursor(projection, listOf(entry(documentId)))

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor = cursor(projection, entries.filter { it.parent == parentDocumentId })

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        var parent = entry(documentId).parent
        while (parent != null) {
            if (parent == parentDocumentId) return true
            parent = entry(parent).parent
        }
        return false
    }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Read-only test fixture")
        return ParcelFileDescriptor.open(
            entry(documentId).file ?: throw FileNotFoundException(documentId),
            ParcelFileDescriptor.MODE_READ_ONLY,
        )
    }

    private fun entry(id: String): Entry = entries.firstOrNull { it.id == id }
        ?: throw FileNotFoundException(id)

    private fun cursor(projection: Array<out String>?, rows: List<Entry>): Cursor = MatrixCursor(
        projection ?: arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_FLAGS, Document.COLUMN_LAST_MODIFIED,
        ),
    ).apply {
        rows.forEach { entry ->
            addRow(columnNames.map { column ->
                when (column) {
                    Document.COLUMN_DOCUMENT_ID -> entry.id
                    Document.COLUMN_DISPLAY_NAME -> entry.name
                    Document.COLUMN_MIME_TYPE -> entry.mime
                    Document.COLUMN_SIZE -> entry.file?.length() ?: 0L
                    Document.COLUMN_LAST_MODIFIED -> 1000L
                    Document.COLUMN_FLAGS -> 0
                    else -> null
                }
            }.toTypedArray<Any?>())
        }
    }
}
