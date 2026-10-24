package app.yomi.source.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalOrderTest {

    @Test
    fun `chapter 2 comes before chapter 10`() {
        val sorted = listOf("Chapter 10", "Chapter 2").sortedWith(NaturalOrder)

        assertEquals(listOf("Chapter 2", "Chapter 10"), sorted)
    }

    @Test
    fun `numeric prefixes of different lengths sort numerically`() {
        val sorted = listOf("100.jpg", "9.jpg", "20.jpg").sortedWith(NaturalOrder)

        assertEquals(listOf("9.jpg", "20.jpg", "100.jpg"), sorted)
    }

    @Test
    fun `leading zeros do not break the order`() {
        val sorted = listOf("007.cbz", "010.cbz", "002.cbz").sortedWith(NaturalOrder)

        assertEquals(listOf("002.cbz", "007.cbz", "010.cbz"), sorted)
    }

    @Test
    fun `case is ignored`() {
        assertTrue(NaturalOrder.compare("alpha", "Beta") < 0)
        assertTrue(NaturalOrder.compare("Alpha", "beta") < 0)
    }

    @Test
    fun `equal names compare as equal`() {
        assertEquals(0, NaturalOrder.compare("Chapter 01", "chapter 1"))
    }

    @Test
    fun `mixed Arabic Persian and Latin chapter digits sort by value`() {
        val names = listOf("الفصل 10", "الفصل 9", "الفصل ٢", "الفصل ۵")

        assertEquals(
            listOf("الفصل ٢", "الفصل ۵", "الفصل 9", "الفصل 10"),
            names.sortedWith(NaturalOrder),
        )
    }

    @Test
    fun `Arabic leading zeros and long runs do not lose precision`() {
        assertEquals(0, NaturalOrder.compare("الفصل ٠٠٢", "الفصل 2"))
        assertTrue(NaturalOrder.compare("١".repeat(30), "9".repeat(29)) > 0)
        assertTrue(NaturalOrder.compare("٢".repeat(30), "3".repeat(30)) < 0)
    }
}
