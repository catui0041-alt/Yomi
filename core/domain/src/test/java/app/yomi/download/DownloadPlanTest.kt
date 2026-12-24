package app.yomi.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadPlanTest {

    private fun task(
        chapter: String,
        state: DownloadState = DownloadState.Queued,
    ) = DownloadTask(mangaId = 1, chapterUrl = chapter, state = state)

    @Test
    fun `starts queued chapters in the order the reader chose`() {
        val tasks = listOf(task("a"), task("b"), task("c"))

        assertEquals(listOf("a", "b"), nextDownloads(tasks).map { it.chapterUrl })
    }

    @Test
    fun `running chapters count against the budget`() {
        val tasks = listOf(
            task("a", DownloadState.Running),
            task("b", DownloadState.Queued),
            task("c", DownloadState.Queued),
        )

        assertEquals(listOf("b"), nextDownloads(tasks, limit = 2).map { it.chapterUrl })
        assertEquals(emptyList<String>(), nextDownloads(tasks, limit = 1).map { it.chapterUrl })
    }

    @Test
    fun `a paused chapter is not started by a scheduler pass`() {
        val tasks = listOf(task("a", DownloadState.Paused), task("b"))

        assertEquals(listOf("b"), nextDownloads(tasks).map { it.chapterUrl })
    }

    @Test
    fun `no budget means no work`() {
        val tasks = listOf(task("a"))

        assertEquals(emptyList<DownloadTask>(), nextDownloads(tasks, limit = 0))
        assertEquals(emptyList<DownloadTask>(), nextDownloads(emptyList()))
    }

    @Test
    fun `space is refused when the reserve would be eaten`() {
        val free = 500L * 1024 * 1024
        val reserve = 200L * 1024 * 1024

        // Exactly the reserve left is acceptable; one byte more is not.
        assertTrue(spaceAllows(free, 300L * 1024 * 1024, reserve))
        assertFalse(spaceAllows(free, 300L * 1024 * 1024 + 1, reserve))
    }

    @Test
    fun `an unknown size never passes the space check`() {
        assertFalse(spaceAllows(freeBytes = Long.MAX_VALUE, requiredBytes = -1))
    }

    @Test
    fun `resume asks only for pages that are not on disk`() {
        assertEquals(listOf(0, 2, 3), missingPages(total = 4, stored = setOf(1)))
        assertEquals(emptyList<Int>(), missingPages(total = 0, stored = emptySet()))
        assertEquals(emptyList<Int>(), missingPages(total = 3, stored = setOf(0, 1, 2)))
    }

    @Test
    fun `chapter capacity is a floor and never negative`() {
        val reserve = 100L
        assertEquals(4, chaptersThatFit(freeBytes = 500, averageChapterBytes = 100, reserveBytes = reserve))
        assertEquals(0, chaptersThatFit(freeBytes = 150, averageChapterBytes = 100, reserveBytes = reserve))
        assertEquals(0, chaptersThatFit(freeBytes = 500, averageChapterBytes = 0, reserveBytes = reserve))
    }
}
