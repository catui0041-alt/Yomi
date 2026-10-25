package app.yomi.source

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Row ids are the join key between the library, chapters, progress and backups.
 * A change here would orphan every existing row, so the exact values are pinned.
 */
class MangaIdTest {

    @Test
    fun `local ids keep their historical value`() {
        assertEquals(-2619423093856213882L, mangaId("local", "One Piece"))
    }

    @Test
    fun `extension ids keep their historical value`() {
        assertEquals(
            -56689765425283693L,
            mangaId("mihon:42", "https://site/one"),
        )
    }

    @Test
    fun `moving a character across the source boundary changes the id`() {
        assertNotEquals(mangaId("ab", "c"), mangaId("a", "bc"))
    }
}
