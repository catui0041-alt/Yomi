package app.yomi.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpreadsTest {

    @Test
    fun `an empty chapter has no spreads`() {
        assertTrue(spreads(0).isEmpty())
    }

    @Test
    fun `a single page is its own spread`() {
        val result = spreads(1)
        assertEquals(1, result.size)
        assertEquals(0..0, result.first().pages)
    }

    @Test
    fun `the cover stands alone then pages pair`() {
        val result = spreads(5)

        assertEquals(listOf(0..0, 1..2, 3..4), result.map { it.pages })
    }

    @Test
    fun `an odd chapter ends with a single page spread`() {
        val result = spreads(4)

        assertEquals(listOf(0..0, 1..2, 3..3), result.map { it.pages })
    }

    @Test
    fun `western layout pairs from the first page`() {
        val result = spreads(4, firstPageAlone = false)

        assertEquals(listOf(0..1, 2..3), result.map { it.pages })
    }

    @Test
    fun `progress maps to the spread that contains the page`() {
        val result = spreads(10)

        assertEquals(0, spreadIndexForPage(0, result))
        assertEquals(1, spreadIndexForPage(2, result))
        assertEquals(2, spreadIndexForPage(4, result))
        assertEquals(3, spreadIndexForPage(6, result))
    }

    @Test
    fun `a page past the end falls back to the last spread`() {
        val result = spreads(10)

        assertEquals(result.lastIndex, spreadIndexForPage(99, result))
    }

    @Test
    fun `spread progress is its last page so the chapter can complete`() {
        val result = spreads(5)

        assertEquals(2, result[1].last)
        assertEquals(4, result[2].last)
    }

    @Test
    fun `RTL shows the earlier page on the right`() {
        val spread = Spread(4..5)

        assertEquals(listOf(4, 5), displayOrder(spread, rightToLeft = false))
        assertEquals(listOf(5, 4), displayOrder(spread, rightToLeft = true))
    }
}
