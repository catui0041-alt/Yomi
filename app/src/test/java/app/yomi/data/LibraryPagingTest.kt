package app.yomi.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryPagingTest {

    private fun title(id: Long, inLibrary: Boolean = true) = MangaEntity(
        id = id,
        sourceId = "local",
        url = "title-$id",
        title = "Title $id",
        coverUrl = null,
        author = null,
        description = null,
        inLibrary = inLibrary,
    )

    @Test
    fun `keyset pages cover every library row exactly once`() = runBlocking {
        val dao = FakeDao()
        (1L..25L).forEach { id -> dao.upsertManga(title(id)) }
        dao.upsertManga(title(26L, inLibrary = false))
        dao.upsertChapters(listOf(ChapterEntity(3, "c1", "One", 1f, read = true)))
        val repo = LibraryRepository(dao)

        val first = repo.libraryPage(limit = 10)
        val second = repo.libraryPage(afterId = first.last().manga.id, limit = 10)
        val third = repo.libraryPage(afterId = second.last().manga.id, limit = 10)
        val last = repo.libraryPage(afterId = third.last().manga.id, limit = 10)

        assertEquals(List(25) { it + 1L }, (first + second + third).map { it.manga.id })
        assertTrue(last.isEmpty())
        assertEquals(1, first.first { it.manga.id == 3L }.readChapters)
        assertEquals(1, first.first { it.manga.id == 3L }.totalChapters)
    }

    @Test
    fun `a removed row does not make the next page skip a title`() = runBlocking {
        val dao = FakeDao()
        (1L..6L).forEach { id -> dao.upsertManga(title(id)) }
        val repo = LibraryRepository(dao)

        val first = repo.libraryPage(limit = 3)
        dao.setInLibrary(2L, false)
        dao.upsertManga(title(0L))
        val second = repo.libraryPage(afterId = first.last().manga.id, limit = 10)

        assertEquals(listOf(1L, 2L, 3L), first.map { it.manga.id })
        assertEquals(listOf(4L, 5L, 6L), second.map { it.manga.id })
    }

    @Test
    fun `a non-positive page size returns nothing`() = runBlocking {
        val dao = FakeDao()
        dao.upsertManga(title(1L))
        val repo = LibraryRepository(dao)

        assertTrue(repo.libraryPage(limit = 0).isEmpty())
        assertTrue(repo.libraryPage(limit = -5).isEmpty())
    }
}
