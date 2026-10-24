package app.yomi.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryActionsTest {

    private val dao = FakeDao()
    private val repo = LibraryRepository(dao)

    private fun seed() = runBlocking {
        repo.saveManga(
            MangaEntity(
                id = 1,
                sourceId = "local",
                url = "Alpha",
                title = "Alpha",
                coverUrl = null,
                author = null,
                description = null,
                inLibrary = true,
            ),
        )
        repo.saveChapters(
            listOf(
                ChapterEntity(1, "1", "Chapter 1", 1f, totalPages = 10),
                ChapterEntity(1, "2", "Chapter 2", 2f),
            ),
        )
    }

    @Test
    fun `favorite is stored independently of library membership`() = runBlocking {
        seed()

        repo.setFavorite(1, true)

        assertTrue(requireNotNull(dao.manga(1)).favorite)
        assertTrue(requireNotNull(dao.manga(1)).inLibrary)
        repo.setFavorite(1, false)
        assertFalse(requireNotNull(dao.manga(1)).favorite)
    }

    @Test
    fun `a rescan keeps the favorite flag`() = runBlocking {
        seed()
        repo.setFavorite(1, true)

        repo.saveManga(
            MangaEntity(
                id = 1,
                sourceId = "local",
                url = "Alpha",
                title = "Alpha",
                coverUrl = null,
                author = null,
                description = null,
                inLibrary = true,
            ),
        )

        assertTrue(requireNotNull(dao.manga(1)).favorite)
    }

    @Test
    fun `marking a chapter read completes it at the reported page count`() = runBlocking {
        seed()

        repo.setChapterRead(1, "1", read = true)

        val chapter = dao.chapters(1).first { it.url == "1" }
        assertTrue(chapter.read)
        assertEquals(9, chapter.lastPageRead)
    }

    @Test
    fun `marking a chapter unread clears its resume position`() = runBlocking {
        seed()
        repo.setChapterRead(1, "1", read = true)

        repo.setChapterRead(1, "1", read = false)

        val chapter = dao.chapters(1).first { it.url == "1" }
        assertFalse(chapter.read)
        assertEquals(0, chapter.lastPageRead)
    }

    @Test
    fun `mark all read completes every chapter without inventing pages`() = runBlocking {
        seed()

        repo.markAllChaptersRead(1)

        val chapters = dao.chapters(1)
        assertTrue(chapters.all { it.read })
        assertEquals(9, chapters.first { it.url == "1" }.lastPageRead)
        // Chapter 2 never reported a page count; its position must not be guessed.
        assertEquals(0, chapters.first { it.url == "2" }.lastPageRead)
    }
}
