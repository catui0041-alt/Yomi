package app.yomi.download

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadEngineTest {

    private val bytes = PNG_PAGE

    private class MapFetcher(
        private val payloads: Map<String, ByteArray>,
    ) : PageFetcher {
        val requested = mutableListOf<String>()

        override suspend fun fetch(url: String): ByteArray {
            requested += url
            return payloads[url] ?: error("unexpected request $url")
        }
    }

    private class FakeFetcher(
        private val payload: ByteArray,
        private val failing: Set<String> = emptySet(),
    ) : PageFetcher {
        val requested = mutableListOf<String>()

        override suspend fun fetch(url: String): ByteArray {
            requested += url
            if (url in failing) error("source refused $url")
            return payload
        }
    }

    private class FakeStorage(private var free: Long = Long.MAX_VALUE) : ChapterStorage {
        private val chapters = mutableMapOf<Pair<Long, String>, MutableMap<Int, ByteArray>>()
        private val totals = mutableMapOf<Pair<Long, String>, Int>()
        var failWriteAt: Int? = null

        fun seed(mangaId: Long, chapterUrl: String, index: Int) {
            chapters.getOrPut(mangaId to chapterUrl) { mutableMapOf() }[index] = PNG_PAGE
        }

        fun stored(mangaId: Long, chapterUrl: String): Set<Int> =
            chapters[mangaId to chapterUrl]?.keys?.toSet() ?: emptySet()

        fun total(mangaId: Long, chapterUrl: String): Int? = totals[mangaId to chapterUrl]

        fun setFree(value: Long) {
            free = value
        }

        override suspend fun storedPages(
            mangaId: Long,
            chapterUrl: String,
            total: Int,
        ): Set<Int> = stored(mangaId, chapterUrl)

        override suspend fun writePage(
            mangaId: Long,
            chapterUrl: String,
            index: Int,
            bytes: ByteArray,
        ) {
            if (index == failWriteAt) error("disk full")
            chapters.getOrPut(mangaId to chapterUrl) { mutableMapOf() }[index] = bytes
        }

        override suspend fun markTotal(mangaId: Long, chapterUrl: String, total: Int) {
            totals[mangaId to chapterUrl] = total
        }

        override fun freeBytes(): Long = free
    }

    private fun urls(count: Int) = (0 until count).map { "https://example.test/page/$it.jpg" }

    @Test
    fun `a fresh chapter is fetched once per page and marked complete`() = runBlocking {
        val fetcher = FakeFetcher(bytes)
        val storage = FakeStorage()
        val progress = mutableListOf<Pair<Int, Int>>()

        val result = DownloadEngine(fetcher, storage, reserveBytes = 0)
            .runChapter(1L, "chapter-1", urls(3)) { stored, total -> progress += stored to total }

        assertEquals(DownloadResult.Stored(3), result)
        assertEquals(urls(3), fetcher.requested)
        assertEquals(setOf(0, 1, 2), storage.stored(1L, "chapter-1"))
        assertEquals(3, storage.total(1L, "chapter-1"))
        assertEquals(listOf(0 to 3, 1 to 3, 2 to 3, 3 to 3), progress)
    }

    @Test
    fun `a resumed chapter asks only for what is missing`() = runBlocking {
        val fetcher = FakeFetcher(bytes)
        val storage = FakeStorage().apply { seed(1L, "chapter-1", 1) }

        val result = DownloadEngine(fetcher, storage, reserveBytes = 0)
            .runChapter(1L, "chapter-1", urls(3))

        assertEquals(DownloadResult.Stored(3), result)
        assertEquals(listOf(urls(3)[0], urls(3)[2]), fetcher.requested)
    }

    @Test
    fun `a complete chapter on disk costs no request at all`() = runBlocking {
        val fetcher = FakeFetcher(bytes)
        val storage = FakeStorage().apply {
            seed(1L, "chapter-1", 0)
            seed(1L, "chapter-1", 1)
        }

        val result = DownloadEngine(fetcher, storage, reserveBytes = 0)
            .runChapter(1L, "chapter-1", urls(2))

        assertEquals(DownloadResult.Stored(2), result)
        assertTrue(fetcher.requested.isEmpty())
    }

    @Test
    fun `a failed page keeps the pages before it and reports the reason`() = runBlocking {
        val fetcher = FakeFetcher(bytes, failing = setOf(urls(3)[2]))
        val storage = FakeStorage()

        val result = DownloadEngine(fetcher, storage, reserveBytes = 0)
            .runChapter(1L, "chapter-1", urls(3))

        assertEquals(DownloadResult.Partial(2, 3, "source refused ${urls(3)[2]}"), result)
        assertEquals(setOf(0, 1), storage.stored(1L, "chapter-1"))
        // A partial chapter must not claim to be complete, or the reader would
        // open it offline and hit a missing page.
        assertNull(storage.total(1L, "chapter-1"))
    }

    @Test
    fun `a failed write is reported instead of counted as stored`() = runBlocking {
        val fetcher = FakeFetcher(bytes)
        val storage = FakeStorage().apply { failWriteAt = 1 }

        val result = DownloadEngine(fetcher, storage, reserveBytes = 0)
            .runChapter(1L, "chapter-1", urls(3))

        assertEquals(DownloadResult.Partial(1, 3, "disk full"), result)
        assertEquals(setOf(0), storage.stored(1L, "chapter-1"))
    }

    @Test
    fun `a page that does not fit is refused before it is written`() = runBlocking {
        val fetcher = FakeFetcher(bytes)
        val storage = FakeStorage(free = 20)

        val result = DownloadEngine(fetcher, storage, reserveBytes = 20)
            .runChapter(1L, "chapter-1", urls(3))

        assertEquals(DownloadResult.NoSpace(0, 3), result)
        assertEquals(setOf<Int>(), storage.stored(1L, "chapter-1"))
        // One page is fetched to learn its size; the rest are never requested.
        assertEquals(listOf(urls(3)[0]), fetcher.requested)
    }

    @Test
    fun `a chapter with no pages is not a success`() = runBlocking {
        val result = DownloadEngine(FakeFetcher(bytes), FakeStorage(), reserveBytes = 0)
            .runChapter(1L, "chapter-1", emptyList())

        assertEquals(DownloadResult.Partial(0, 0, "no pages"), result)
    }

    @Test
    fun `an html page is reported as invalid and never stored`() = runBlocking {
        val html = "<html><body>404 not found</body></html>".toByteArray()
        val fetcher = FakeFetcher(html)
        val storage = FakeStorage()

        val result = DownloadEngine(fetcher, storage, reserveBytes = 0)
            .runChapter(1L, "chapter-1", urls(3))

        assertEquals(DownloadResult.Partial(0, 3, "invalid image"), result)
        assertEquals(emptySet<Int>(), storage.stored(1L, "chapter-1"))
        assertNull(storage.total(1L, "chapter-1"))
        assertEquals(listOf(urls(3)[0]), fetcher.requested)
    }

    @Test
    fun `an invalid page keeps earlier valid pages and does not complete the chapter`() = runBlocking {
        val storage = FakeStorage().apply { seed(1L, "chapter-1", 0) }
        val fetcher = MapFetcher(
            mapOf(
                urls(3)[1] to "<html>error</html>".toByteArray(),
                urls(3)[2] to PNG_PAGE,
            ),
        )

        val result = DownloadEngine(fetcher, storage, reserveBytes = 0)
            .runChapter(1L, "chapter-1", urls(3))

        assertEquals(DownloadResult.Partial(1, 3, "invalid image"), result)
        assertEquals(setOf(0), storage.stored(1L, "chapter-1"))
        assertNull(storage.total(1L, "chapter-1"))
        assertEquals(listOf(urls(3)[1]), fetcher.requested)
    }

    @Test
    fun `an empty page is rejected`() = runBlocking {
        val storage = FakeStorage()

        val result = DownloadEngine(FakeFetcher(ByteArray(0)), storage, reserveBytes = 0)
            .runChapter(1L, "chapter-1", urls(2))

        assertEquals(DownloadResult.Partial(0, 2, "invalid image"), result)
        assertEquals(emptySet<Int>(), storage.stored(1L, "chapter-1"))
        assertNull(storage.total(1L, "chapter-1"))
    }

    @Test
    fun `a truncated page is rejected`() = runBlocking {
        val truncated = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)
        val storage = FakeStorage()

        val result = DownloadEngine(FakeFetcher(truncated), storage, reserveBytes = 0)
            .runChapter(1L, "chapter-1", urls(2))

        assertEquals(DownloadResult.Partial(0, 2, "invalid image"), result)
        assertEquals(emptySet<Int>(), storage.stored(1L, "chapter-1"))
        assertNull(storage.total(1L, "chapter-1"))
    }

    @Test
    fun `an oversized page is rejected before it is stored`() = runBlocking {
        val oversized = ByteArray(PageImageValidator.MAX_PAGE_BYTES + 1)
        PNG_PAGE.copyInto(oversized)
        val storage = FakeStorage()

        val result = DownloadEngine(FakeFetcher(oversized), storage, reserveBytes = 0)
            .runChapter(1L, "chapter-1", urls(2))

        assertEquals(DownloadResult.Partial(0, 2, "invalid image"), result)
        assertEquals(emptySet<Int>(), storage.stored(1L, "chapter-1"))
        assertNull(storage.total(1L, "chapter-1"))
    }
}

private val PNG_PAGE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
