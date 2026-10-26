package app.yomi.data

import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySortTest {

    private fun manga(
        id: Long,
        title: String,
        lastReadAt: Long = 0L,
        addedAt: Long = 0L,
        favorite: Boolean = false,
        sourceId: String = "local",
    ) = MangaEntity(
        id = id,
        sourceId = sourceId,
        url = "/$title",
        title = title,
        coverUrl = null,
        author = null,
        description = null,
        inLibrary = true,
        lastReadAt = lastReadAt,
        addedAt = addedAt,
        favorite = favorite,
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

    @Test
    fun `shelf rows keep the same order and search rules`() {
        val rows = shelf.map { LibraryEntry(it, totalChapters = 12, readChapters = 3) }

        assertEquals(
            listOf("Alpha", "beta", "gamma"),
            sortLibraryEntries(rows, LibrarySort.Title).map { it.manga.title },
        )
        assertEquals(
            listOf(1L, 3L, 2L),
            sortLibraryEntries(rows, LibrarySort.RecentlyRead).map { it.manga.id },
        )
        assertEquals(
            listOf(1L),
            searchLibraryEntries(rows, "bet").map { it.manga.id },
        )
    }

    @Test
    fun `shelf progress is a safe fraction`() {
        val row = LibraryEntry(manga(id = 1, title = "Alpha"), totalChapters = 8, readChapters = 2)

        assertEquals(0.25f, row.progress, 0.0001f)
        assertEquals(0f, row.copy(totalChapters = 0, readChapters = 4).progress, 0.0001f)
        assertEquals(1f, row.copy(readChapters = 99).progress, 0.0001f)
    }

    @Test
    fun `unread filter needs at least one unread chapter`() {
        val rows = listOf(
            LibraryEntry(
                manga(id = 1, title = "Finished", favorite = true),
                totalChapters = 4,
                readChapters = 4,
            ),
            LibraryEntry(
                manga(id = 2, title = "In progress"),
                totalChapters = 3,
                readChapters = 1,
            ),
            LibraryEntry(
                manga(id = 3, title = "No chapters yet"),
                totalChapters = 0,
                readChapters = 0,
            ),
        )

        assertEquals(rows, filterLibraryEntries(rows, LibraryFilter.All))
        assertEquals(
            listOf(2L),
            filterLibraryEntries(rows, LibraryFilter.Unread).map { it.manga.id },
        )
        assertEquals(
            listOf(1L),
            filterLibraryEntries(rows, LibraryFilter.Favorites).map { it.manga.id },
        )
        assertEquals(2, rows[1].unreadChapters)
        assertEquals(0, rows[2].unreadChapters)
    }

    @Test
    fun `a null source keeps every shelf row in order`() {
        val rows = listOf(
            LibraryEntry(manga(id = 1, title = "Alpha"), totalChapters = 0, readChapters = 0),
            LibraryEntry(
                manga(id = 2, title = "Beta", sourceId = "mihon:7"),
                totalChapters = 0,
                readChapters = 0,
            ),
        )

        assertEquals(rows, filterLibraryEntriesBySource(rows, null))
    }

    @Test
    fun `source filter keeps only exact matches and their order`() {
        val rows = listOf(
            LibraryEntry(manga(id = 1, title = "Alpha"), totalChapters = 0, readChapters = 0),
            LibraryEntry(
                manga(id = 2, title = "Beta", sourceId = "mihon:7"),
                totalChapters = 0,
                readChapters = 0,
            ),
            LibraryEntry(
                manga(id = 3, title = "Gamma", sourceId = "mihon:7"),
                totalChapters = 0,
                readChapters = 0,
            ),
            LibraryEntry(
                manga(id = 4, title = "Delta", sourceId = "mihon:70"),
                totalChapters = 0,
                readChapters = 0,
            ),
        )

        assertEquals(
            listOf(2L, 3L),
            filterLibraryEntriesBySource(rows, "mihon:7").map { it.manga.id },
        )
        assertEquals(
            emptyList<Long>(),
            filterLibraryEntriesBySource(rows, "missing").map { it.manga.id },
        )
    }
}
