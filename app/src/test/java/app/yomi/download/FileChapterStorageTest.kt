package app.yomi.download

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileChapterStorageTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val page = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    private fun storage() = FileChapterStorage(temp.newFolder("downloads"))

    @Test
    fun `a chapter with all pages is complete and listed`() = runBlocking {
        val storage = storage()
        for (index in 0..2) storage.writePage(1L, "chapter-1", index, page)
        storage.markTotal(1L, "chapter-1", 3)

        assertEquals(setOf(0, 1, 2), storage.storedPages(1L, "chapter-1", 3))
        assertTrue(storage.isComplete(1L, "chapter-1"))
        assertEquals(3, storage.localPages(1L, "chapter-1")?.size)
        assertEquals(
            listOf("chapter-1"),
            storage.downloadedChapters(1L).map { it.chapterUrl },
        )
    }

    @Test
    fun `a chapter missing a middle page is not complete`() = runBlocking {
        val storage = storage()
        for (index in 0..2) storage.writePage(1L, "chapter-1", index, page)
        storage.markTotal(1L, "chapter-1", 3)

        val pages = storage.localPages(1L, "chapter-1")
        assertNotNull(pages)
        val middle = File(pages!![1].removePrefix("file://"))
        assertTrue(middle.delete())

        assertEquals(setOf(0, 2), storage.storedPages(1L, "chapter-1", 3))
        assertFalse(storage.isComplete(1L, "chapter-1"))
        assertNull(storage.localPages(1L, "chapter-1"))
        assertTrue(storage.downloadedChapters(1L).isEmpty())
        assertTrue(storage.completedChapters(1L, listOf("chapter-1")).isEmpty())
    }

    @Test
    fun `a zero-length page is not complete`() = runBlocking {
        val storage = storage()
        storage.writePage(1L, "chapter-1", 0, page)
        storage.writePage(1L, "chapter-1", 1, ByteArray(0))
        storage.writePage(1L, "chapter-1", 2, page)
        storage.markTotal(1L, "chapter-1", 3)

        assertFalse(storage.isComplete(1L, "chapter-1"))
        assertNull(storage.localPages(1L, "chapter-1"))
        assertTrue(storage.downloadedChapters(1L).isEmpty())
        // The stored page set is the source the engine resumes from.
        assertEquals(setOf(0, 2), storage.storedPages(1L, "chapter-1", 3))
    }

    @Test
    fun `a partially stored chapter lets the engine resume only missing pages`() = runBlocking {
        val storage = storage()
        storage.writePage(1L, "chapter-1", 0, page)
        storage.writePage(1L, "chapter-1", 2, page)
        val requested = mutableListOf<String>()
        val fetcher = object : PageFetcher {
            override suspend fun fetch(url: String): ByteArray {
                requested += url
                return page
            }
        }

        val result = DownloadEngine(fetcher, storage, reserveBytes = 0)
            .runChapter(1L, "chapter-1", listOf("u0", "u1", "u2"))

        assertEquals(DownloadResult.Stored(3), result)
        assertEquals(listOf("u1"), requested)
        assertTrue(storage.isComplete(1L, "chapter-1"))
        assertEquals(setOf(0, 1, 2), storage.storedPages(1L, "chapter-1", 3))
    }
}
