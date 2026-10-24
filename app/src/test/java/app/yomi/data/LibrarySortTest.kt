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
}
