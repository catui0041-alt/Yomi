package app.yomi.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ReaderImageKeyTest {

    @Test
    fun `the first attempt keeps a stable key`() {
        assertEquals(
            "https://cdn.example/page.jpg#retry=0",
            readerPageMemoryKey("https://cdn.example/page.jpg"),
        )
    }

    @Test
    fun `a retry never reuses the failed attempt's key`() {
        val first = readerPageMemoryKey("https://cdn.example/page.jpg", retry = 0)
        val second = readerPageMemoryKey("https://cdn.example/page.jpg", retry = 1)

        assertNotEquals(first, second)
    }
}
