package app.yomi.data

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
