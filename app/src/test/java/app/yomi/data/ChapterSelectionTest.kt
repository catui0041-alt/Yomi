package app.yomi.data

import app.yomi.source.SChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChapterSelectionTest {

    @Test
    fun `newest in-progress chapter wins over a higher chapter number`() {
        val chapters = listOf(
            chapter(number = 1f, page = 0, read = true, readAt = 100),
            chapter(number = 2f, page = 4, read = false, readAt = 300),
            chapter(number = 50f, page = 7, read = false, readAt = 200),
        )

        assertEquals("Chapter 2", resumeChapter(chapters)?.name)
    }

    @Test
    fun `a read chapter is never resumed as in-progress`() {
        val chapters = listOf(
            chapter(number = 1f, page = 9, read = true, readAt = 500),
            chapter(number = 2f, page = 3, read = false, readAt = 200),
        )

        assertEquals("Chapter 2", resumeChapter(chapters)?.name)
    }

    @Test
    fun `unopened chapters fall back to the first unread one in order`() {
        val chapters = listOf(
            chapter(number = 1f, page = 0, read = true, readAt = 100),
            chapter(number = 2f, page = 0, read = false, readAt = 0),
            chapter(number = 3f, page = 0, read = false, readAt = 0),
        )

        assertEquals("Chapter 2", resumeChapter(chapters)?.name)
    }

    @Test
    fun `when everything is read the most recent chapter is offered again`() {
        val chapters = listOf(
            chapter(number = 1f, page = 9, read = true, readAt = 100),
            chapter(number = 2f, page = 9, read = true, readAt = 400),
            chapter(number = 3f, page = 9, read = true, readAt = 200),
        )

        assertEquals("Chapter 2", resumeChapter(chapters)?.name)
    }

    @Test
    fun `a title with no chapters has no primary action`() {
        assertNull(resumeChapter(emptyList()))
    }

    @Test
    fun `chapter search is trimmed, case-insensitive and stays ordered`() {
        val chapters = listOf(
            chapter(number = 1f, page = 0, read = false, readAt = 0).copy(name = "Chapter 1"),
            chapter(number = 2f, page = 0, read = false, readAt = 0).copy(name = "Side story"),
            chapter(number = 3f, page = 0, read = false, readAt = 0).copy(name = "chapter 12"),
        )

        assertEquals(chapters, filterChapters(chapters, "   "))
        assertEquals(
            listOf("Chapter 1", "chapter 12"),
            filterChapters(chapters, "CHAPTER").map { it.name },
        )
        assertEquals(
            listOf("Side story"),
            filterChapters(chapters, " story ").map { it.name },
        )
        assertEquals(emptyList<String>(), filterChapters(chapters, "42").map { it.name })
    }

    @Test
    fun `chapter list order toggles without touching chapter data`() {
        val chapters = listOf(
            chapter(number = 3f, page = 0, read = false, readAt = 0),
            chapter(number = 1f, page = 0, read = false, readAt = 0),
            chapter(number = 2f, page = 0, read = false, readAt = 0),
        )

        assertEquals(
            listOf(1f, 2f, 3f),
            orderChapters(chapters, ChapterOrder.OldestFirst).map { it.number },
        )
        assertEquals(
            listOf(3f, 2f, 1f),
            orderChapters(chapters, ChapterOrder.NewestFirst).map { it.number },
        )
        // The caller's list is untouched; a screen toggle is not a data change.
        assertEquals(listOf(3f, 1f, 2f), chapters.map { it.number })
    }

    @Test
    fun `a refresh only reports chapters the shelf has never stored`() {
        val existing = listOf(
            chapter(number = 1f, page = 9, read = true, readAt = 10),
            chapter(number = 2f, page = 3, read = false, readAt = 20),
        )
        val incoming = listOf(
            SChapter(url = "chapter-1.0", name = "Chapter 1", number = 1f),
            // A renamed chapter is an update to a known row, not a new chapter.
            SChapter(url = "chapter-2.0", name = "Chapter 2 remastered", number = 2f),
            SChapter(url = "chapter-3.0", name = "Chapter 3", number = 3f),
        )

        assertEquals(listOf("chapter-3.0"), newChapterUrls(existing, incoming))
        assertEquals(emptyList<String>(), newChapterUrls(existing, emptyList()))
    }

    private fun chapter(
        number: Float,
        page: Int,
        read: Boolean,
        readAt: Long,
    ) = ChapterEntity(
        mangaId = 1,
        url = "chapter-$number",
        name = "Chapter ${number.toInt()}",
        number = number,
        read = read,
        lastPageRead = page,
        lastReadAt = readAt,
        totalPages = 10,
    )
}
