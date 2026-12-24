package app.yomi.ui.updates

import app.yomi.data.MangaEntity
import app.yomi.data.UnreadChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {

    private fun item(id: Long, uploadedAt: Long, url: String) = UnreadChapter(
        manga = MangaEntity(
            id = id,
            sourceId = "local",
            url = "/$id",
            title = "Title $id",
            coverUrl = null,
            author = null,
            description = null,
            inLibrary = true,
        ),
        chapterUrl = url,
        chapterName = "Chapter $uploadedAt",
        uploadedAt = uploadedAt,
    )

    @Test
    fun `updates group by title, newest first, and mark chapters after the visit`() {
        val items = listOf(
            item(1, 100, "a"),
            item(1, 300, "b"),
            item(1, 200, "c"),
            item(2, 500, "d"),
            item(2, 50, "e"),
        )

        val groups = buildUpdateGroups(items, mapOf(1L to 150L))

        assertEquals(listOf(2L, 1L), groups.map { it.manga.id })
        val one = groups.first { it.manga.id == 1L }
        assertEquals(listOf("b", "c", "a"), one.chapters.map { it.chapterUrl })
        assertEquals(3, one.unreadCount)
        assertEquals(2, one.newCount)
        assertTrue(one.hasNew)
        val two = groups.first { it.manga.id == 2L }
        assertEquals(0, two.newCount)
        assertFalse(two.hasNew)
    }

    @Test
    fun `a title never opened stays badge-free and long chapter lists are capped`() {
        val items = (1..8).map { index -> item(5, index * 10L, "c$index") }

        val groups = buildUpdateGroups(items, emptyMap())

        assertEquals(1, groups.size)
        assertEquals(5, groups.single().chapters.size)
        assertEquals(8, groups.single().unreadCount)
        assertEquals(80L, groups.single().chapters.first().uploadedAt)
        assertEquals(0, groups.single().newCount)
        assertFalse(groups.single().hasNew)
    }

    @Test
    fun `no unread chapters means no update groups`() {
        assertTrue(buildUpdateGroups(emptyList(), mapOf(1L to 100L)).isEmpty())
    }
}
