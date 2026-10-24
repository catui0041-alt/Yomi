package app.yomi.data

import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySortTest {

    private fun manga(
        id: Long,
        title: String,
        lastReadAt: Long = 0L,
        addedAt: Long = 0L,
    ) = MangaEntity(
        id = id,
        sourceId = "local",
        url = "/$title",
        title = title,
        coverUrl = null,
        author = null,
        description = null,
        inLibrary = true,
        lastReadAt = lastReadAt,
        addedAt = addedAt,
    )

    private val shelf = listOf(
        manga(id = 1, title = "beta", lastReadAt = 30L, addedAt = 100L),
        manga(id = 2, title = "Alpha", lastReadAt = 0L, addedAt = 300L),
        manga(id = 3, title = "gamma", lastReadAt = 10L, addedAt = 200L),
    )

    @Test
    fun `title order ignores case`() {
        val sorted = sortLibrary(shelf, LibrarySort.Title)

        assertEquals(listOf("Alpha", "beta", "gamma"), sorted.map { it.title })
    }

    @Test
    fun `recently read puts the latest read first`() {
        val sorted = sortLibrary(shelf, LibrarySort.RecentlyRead)

        assertEquals(listOf(1L, 3L, 2L), sorted.map { it.id })
    }

    @Test
    fun `recently added uses the original add time, not title`() {
        val sorted = sortLibrary(shelf, LibrarySort.RecentlyAdded)

        assertEquals(listOf(2L, 3L, 1L), sorted.map { it.id })
    }

    @Test
    fun `ties fall back to title order`() {
        val tied = listOf(
            manga(id = 1, title = "Same", lastReadAt = 5L),
            manga(id = 2, title = "Another", lastReadAt = 5L),
        )

        val sorted = sortLibrary(tied, LibrarySort.RecentlyRead)

        assertEquals(listOf("Another", "Same"), sorted.map { it.title })
    }

    @Test
    fun `a blank search leaves the shelf unchanged`() {
        assertEquals(shelf, searchLibrary(shelf, "   "))
    }

    @Test
    fun `search matches title or author ignoring case`() {
        val decorated = listOf(
            manga(id = 1, title = "Solo Leveling").copy(author = "Chugong"),
            manga(id = 2, title = "One Piece").copy(author = "Oda"),
        )

        assertEquals(listOf(1L), searchLibrary(decorated, "solo").map { it.id })
        assertEquals(listOf(2L), searchLibrary(decorated, "oda").map { it.id })
    }

    @Test
    fun `search trims the query and never matches a missing author`() {
        val decorated = listOf(
            manga(id = 1, title = "Alpha").copy(author = null),
            manga(id = 2, title = "Beta").copy(author = "Writer"),
        )

        assertEquals(listOf(2L), searchLibrary(decorated, "  writer  ").map { it.id })
        assertEquals(emptyList<Long>(), searchLibrary(decorated, "nobody").map { it.id })
    }
}
