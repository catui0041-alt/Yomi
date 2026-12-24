package app.yomi.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterNewsTest {

    private fun chapter(uploadedAt: Long, read: Boolean = false) = ChapterEntity(
        mangaId = 1L,
        url = "chapter-$uploadedAt-$read",
        name = "ch $uploadedAt",
        number = 1f,
        read = read,
        uploadedAt = uploadedAt,
    )

    @Test
    fun `the newest upload date wins`() {
        val chapters = listOf(chapter(100), chapter(300), chapter(200))
        assertEquals(300L, latestChapterUpload(chapters))
    }

    @Test
    fun `a title with no chapters has no upload date`() {
        assertEquals(0L, latestChapterUpload(emptyList()))
    }

    @Test
    fun `a title that was never opened never wears the badge`() {
        // seenAt == 0 is the state right after import. A hundred freshly added
        // titles must not turn the shelf into a wall of accent colour.
        assertFalse(hasNewChapters(latestUpload = 500, unreadChapters = 12, seenAt = 0))
    }

    @Test
    fun `nothing is new when every chapter is read`() {
        assertFalse(hasNewChapters(latestUpload = 500, unreadChapters = 0, seenAt = 400))
    }

    @Test
    fun `a chapter uploaded after the last visit is news`() {
        assertTrue(hasNewChapters(latestUpload = 500, unreadChapters = 3, seenAt = 400))
    }

    @Test
    fun `a title whose source reports no dates stays quiet`() {
        // Local folders have no upload time. 0 is not "newer than anything".
        assertFalse(hasNewChapters(latestUpload = 0, unreadChapters = 3, seenAt = 400))
    }

    @Test
    fun `the visited marker only moves forward`() {
        assertEquals(500L, nextSeen(current = 400, uploadedAt = 500))
        assertEquals(400L, nextSeen(current = 400, uploadedAt = 100))
        assertEquals(400L, nextSeen(current = 400, uploadedAt = 400))
    }
}
