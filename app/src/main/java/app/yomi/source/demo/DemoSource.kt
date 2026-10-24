package app.yomi.source.demo

import android.content.Context
import android.net.Uri
import app.yomi.source.SChapter
import app.yomi.source.SManga
import app.yomi.source.SPage
import app.yomi.source.Source
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The guide that ships with the app.
 *
 * A new install has no files, so the library would otherwise be an empty room.
 * This source exposes twelve original pages drawn for Yomi (see
 * `tools/make_demo_pages.py`) through the same [Source] contract as a real
 * shelf. Nothing about the reader is special-cased for it: opening the guide
 * exercises the same import, chapter list, page loading and progress code a
 * person's own manga will use.
 *
 * The PNGs are copied to `filesDir`, not `cacheDir`, so clearing temporary files
 * cannot break the cover that is already stored in the library.
 */
class DemoSource(private val context: Context) : Source {

    override val id: String = ID
    override val name: String = "Yomi field guide"
    override val language: String = "ar"

    override suspend fun popular(page: Int): List<SManga> = listOf(guide())

    override suspend fun search(query: String, page: Int): List<SManga> =
        popular(page).filter { it.title.contains(query, ignoreCase = true) }

    override suspend fun chapters(manga: SManga): List<SChapter> = GUIDE_CHAPTERS.map { it.contract() }

    override suspend fun pages(chapter: SChapter): List<SPage> = withContext(Dispatchers.IO) {
        val spec = GUIDE_CHAPTERS.firstOrNull { it.url == chapter.url }
            ?: return@withContext emptyList()
        val files = ensurePages()
        files.subList(spec.firstPage - 1, spec.lastPage)
            .mapIndexed { index, file -> SPage(index = index, url = Uri.fromFile(file).toString()) }
    }

    /** A stable title, used by the welcome screen and the Browse hero. */
    suspend fun guide(): SManga = withContext(Dispatchers.IO) {
        ensurePages()
        val cover = File(context.filesDir, "guide/cover.png")
        SManga(
            url = TITLE_URL,
            title = "دليل يامي",
            author = "Yomi",
            description = "دليل قصير داخل التطبيق: كيف تصبح ملفاتك مكتبة، وكيف يتذكّر " +
                "القارئ موضعك. صفحاته أصلية ورسمت خصيصًا ليامي. " +
                "A built-in, original field guide — no files or account needed.",
            coverUrl = Uri.fromFile(cover).toString(),
        )
    }

    /** The chapter a first-time reader should land on. */
    fun openingChapter(): SChapter = GUIDE_CHAPTERS.first().contract()

    private fun ensurePages(): List<File> = synchronized(LOCK) {
        val dir = File(context.filesDir, "guide")
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("Could not prepare the built-in guide.")
        }

        val pages = (1..PAGE_COUNT).map { number ->
            val name = "%02d.png".format(number)
            val target = File(dir, name)
            if (!target.exists() || target.length() == 0L) {
                context.assets.open("guide/$name").use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            }
            target
        }

        val cover = File(dir, "cover.png")
        if (!cover.exists() || cover.length() == 0L) {
            context.assets.open("guide_cover.png").use { input ->
                cover.outputStream().use { output -> input.copyTo(output) }
            }
        }
        pages
    }

    private data class GuideChapter(
        val url: String,
        val name: String,
        val number: Float,
        val firstPage: Int,
        val lastPage: Int,
    ) {
        fun contract(): SChapter = SChapter(url = url, name = name, number = number)
    }

    companion object {
        const val ID = "guide"

        private const val TITLE_URL = "yomi-field-guide"
        private const val PAGE_COUNT = 12
        private val LOCK = Any()

        private val GUIDE_CHAPTERS = listOf(
            GuideChapter("$TITLE_URL/start", "١ — البداية", 1f, 1, 6),
            GuideChapter("$TITLE_URL/reading", "٢ — أثناء القراءة", 2f, 7, 12),
        )
    }
}
