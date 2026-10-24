package app.yomi.data

import app.yomi.source.SChapter
import app.yomi.source.SManga
import app.yomi.source.SPage
import app.yomi.source.Source
import app.yomi.source.SourceRegistry
import app.yomi.source.mangaId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The import path is the one place where a bug silently costs the user their
 * library, so it is tested against fakes rather than trusted because the screen
 * looked right.
 */
class ShelfImporterTest {

    @Test
    fun `mangaId is deterministic and differs per source`() {
        val a = mangaId("local", "One Piece")
        val b = mangaId("local", "One Piece")
        val c = mangaId("remote", "One Piece")
        val d = mangaId("local", "One Piece 2")

        assertEquals(a, b)
        assertTrue(a != c)
        assertTrue(a != d)
    }

    @Test
    fun `import stores titles as library entries with their chapters`() = runBlocking {
        val dao = FakeDao()
        val repo = LibraryRepository(dao)
        val source = FakeSource(
            titles = listOf(
                SManga(url = "Alpha", title = "Alpha", coverUrl = "file:///a.jpg"),
                SManga(url = "Beta", title = "Beta"),
            ),
        )
        val report = ShelfImporter(source, repo).importAll()

        assertEquals(2, report.titles)
        assertEquals(4, report.chapters)
        assertTrue(report.failures.isEmpty())
        assertTrue(dao.mangaRows.values.all { it.inLibrary })
        assertEquals(4, dao.chapterRows.size)
        assertNotNull(dao.mangaRows[mangaId("fake", "Alpha")])
    }

    @Test
    fun `importing twice refreshes instead of duplicating`() = runBlocking {
        val dao = FakeDao()
        val source = FakeSource(listOf(SManga(url = "Alpha", title = "Alpha")))
        val importer = ShelfImporter(source, LibraryRepository(dao))

        importer.importAll()
        importer.importAll()

        assertEquals(1, dao.mangaRows.size)
        assertEquals(2, dao.chapterRows.size)
    }

    @Test
    fun `an unreadable shelf is reported, not thrown`() = runBlocking {
        val source = object : Source {
            override val id = "broken"
            override val name = "Broken"
            override val language = "en"
            override suspend fun popular(page: Int): List<SManga> = error("shelf is gone")
            override suspend fun search(query: String, page: Int): List<SManga> = emptyList()
            override suspend fun chapters(manga: SManga): List<SChapter> = emptyList()
            override suspend fun pages(chapter: SChapter): List<SPage> = emptyList()
        }

        val report = ShelfImporter(source, LibraryRepository(FakeDao())).importAll()

        assertEquals(0, report.titles)
        assertEquals(1, report.failures.size)
        assertFalse(report.failures.first().isBlank())
    }

    @Test
    fun `progress is saved without marking a chapter read`() = runBlocking {
        val dao = FakeDao()
        val repo = LibraryRepository(dao)
        ShelfImporter(FakeSource(listOf(SManga(url = "Alpha", title = "Alpha"))), repo).importAll()

        repo.recordRead(mangaId("fake", "Alpha"), "Alpha/1", page = 2, total = 40)

        val chapter = dao.chapterRows[mangaId("fake", "Alpha") to "Alpha/1"]
        assertEquals(2, chapter?.lastPageRead)
        assertFalse(chapter?.read ?: true)
    }

    @Test
    fun `reaching the last page marks the chapter read`() = runBlocking {
        val dao = FakeDao()
        val repo = LibraryRepository(dao)
        ShelfImporter(FakeSource(listOf(SManga(url = "Alpha", title = "Alpha"))), repo).importAll()

        repo.recordRead(mangaId("fake", "Alpha"), "Alpha/1", page = 39, total = 40)

        assertTrue(dao.chapterRows[mangaId("fake", "Alpha") to "Alpha/1"]?.read == true)
    }

    @Test
    fun `rescanning the shelf keeps reading progress and completion`() = runBlocking {
        val dao = FakeDao()
        val repo = LibraryRepository(dao)
        val importer = ShelfImporter(
            FakeSource(listOf(SManga(url = "Alpha", title = "Alpha"))),
            repo,
        )
        importer.importAll()
        val id = mangaId("fake", "Alpha")

        // Page 12 of chapter one, then the last page of chapter two.
        repo.recordRead(id, "Alpha/1", page = 12, total = 40)
        repo.recordRead(id, "Alpha/2", page = 39, total = 40)

        importer.importAll()

        assertEquals(12, dao.chapterRows[id to "Alpha/1"]?.lastPageRead)
        assertFalse(dao.chapterRows[id to "Alpha/1"]?.read ?: true)
        assertTrue(dao.chapterRows[id to "Alpha/2"]?.read == true)
        assertEquals(39, dao.chapterRows[id to "Alpha/2"]?.lastPageRead)
        assertEquals(40, dao.chapterRows[id to "Alpha/2"]?.totalPages)
        assertTrue((dao.chapterRows[id to "Alpha/1"]?.lastReadAt ?: 0L) > 0L)
        assertTrue((dao.mangaRows[id]?.lastReadAt ?: 0L) > 0L)
    }

    @Test
    fun `an unknown page count never marks a chapter read`() = runBlocking {
        val dao = FakeDao()
        val repo = LibraryRepository(dao)
        ShelfImporter(FakeSource(listOf(SManga(url = "Alpha", title = "Alpha"))), repo).importAll()
        val id = mangaId("fake", "Alpha")

        dao.markRead(id, "Alpha/1", page = 0, total = 0, time = 1_000)

        assertFalse(dao.chapterRows[id to "Alpha/1"]?.read ?: true)
        assertEquals(0, dao.chapterRows[id to "Alpha/1"]?.totalPages)
    }

    @Test
    fun `continue reading follows the chapter that was open most recently`() = runBlocking {
        val dao = FakeDao()
        val repo = LibraryRepository(dao)
        ShelfImporter(FakeSource(listOf(SManga(url = "Alpha", title = "Alpha"))), repo).importAll()
        val id = mangaId("fake", "Alpha")

        dao.markRead(id, "Alpha/1", page = 4, total = 40, time = 1_000)
        dao.touch(id, 1_000)
        dao.markRead(id, "Alpha/2", page = 1, total = 40, time = 2_000)
        dao.touch(id, 2_000)

        assertEquals("Alpha/2", repo.observeContinue(6).first().single().chapterUrl)

        // Re-opening an earlier chapter makes it the resume target, even though
        // chapter 2 has the higher number and is newer than chapter 1 was before.
        dao.markRead(id, "Alpha/1", page = 5, total = 40, time = 3_000)
        dao.touch(id, 3_000)

        assertEquals("Alpha/1", repo.observeContinue(6).first().single().chapterUrl)
    }

    @Test
    fun `registry resolves installed sources and refuses unknown ids`() {
        val registry = SourceRegistry(listOf(FakeSource(emptyList())))
        assertNotNull(registry.byId("fake"))
        assertNull(registry.byId("not-installed"))
    }

    private class FakeSource(titles: List<SManga>) : Source {
        override val id = "fake"
        override val name = "Fake"
        override val language = "en"
        private val titles = titles

        override suspend fun popular(page: Int): List<SManga> = titles

        override suspend fun search(query: String, page: Int): List<SManga> =
            titles.filter { it.title.contains(query, ignoreCase = true) }

        override suspend fun chapters(manga: SManga): List<SChapter> = listOf(
            SChapter(url = "${manga.url}/1", name = "Chapter 1", number = 1f),
            SChapter(url = "${manga.url}/2", name = "Chapter 2", number = 2f),
        )

        override suspend fun pages(chapter: SChapter): List<SPage> = emptyList()
    }
}
