package app.yomi.data

import app.yomi.source.SChapter
import app.yomi.source.SManga
import app.yomi.source.SPage
import app.yomi.source.Source
import app.yomi.source.SourceRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryUpdaterTest {

    private class FakeSource(private var chapterList: List<SChapter>) : Source {
        override val id = "fake"
        override val name = "Fake"
        override val language = "en"

        override suspend fun popular(page: Int): List<SManga> = emptyList()

        override suspend fun search(query: String, page: Int): List<SManga> = emptyList()

        override suspend fun chapters(manga: SManga): List<SChapter> = chapterList

        override suspend fun pages(chapter: SChapter): List<SPage> = emptyList()
    }

    private val title = MangaEntity(
        id = 1L,
        sourceId = "fake",
        url = "/title",
        title = "Title",
        coverUrl = null,
        author = null,
        description = null,
        inLibrary = true,
    )

    @Test
    fun `a refresh counts only new chapters and keeps reading progress`() = runBlocking {
        val dao = FakeDao()
        val repository = LibraryRepository(dao)
        dao.upsertManga(title)
        dao.upsertChapters(
            listOf(
                ChapterEntity(
                    mangaId = 1L,
                    url = "c1",
                    name = "One",
                    number = 1f,
                    read = true,
                    lastPageRead = 9,
                    uploadedAt = 50L,
                    lastReadAt = 40L,
                    totalPages = 10,
                ),
            ),
        )
        val source = FakeSource(
            listOf(
                SChapter("c1", "One", 1f, uploadedAt = 50L),
                SChapter("c2", "Two", 2f, uploadedAt = 200L),
            ),
        )
        val updater = LibraryUpdater(SourceRegistry(listOf(source)), repository)

        val arrived = updater.check(title)

        assertEquals(1, arrived)
        val saved = repository.chapters(1L)
        assertEquals(listOf("c1", "c2"), saved.map { it.url })
        val old = saved.first { it.url == "c1" }
        assertEquals(true, old.read)
        assertEquals(9, old.lastPageRead)
        assertEquals(10, old.totalPages)
        assertEquals(40L, old.lastReadAt)
    }

    @Test
    fun `checking the same chapters twice reports no arrivals the second time`() = runBlocking {
        val dao = FakeDao()
        val repository = LibraryRepository(dao)
        dao.upsertManga(title)
        val source = FakeSource(listOf(SChapter("c1", "One", 1f, uploadedAt = 50L)))
        val updater = LibraryUpdater(SourceRegistry(listOf(source)), repository)

        assertEquals(1, updater.check(title))
        assertEquals(0, updater.check(title))
    }
}
