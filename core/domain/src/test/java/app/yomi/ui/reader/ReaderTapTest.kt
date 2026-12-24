package app.yomi.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderTapTest {

    @Test
    fun `left edge goes back in a left-to-right book`() {
        assertEquals(ReaderTap.Previous, readerTapAction(20f, 900f, horizontal = true, rightToLeft = false))
    }

    @Test
    fun `right edge goes forward in a left-to-right book`() {
        assertEquals(ReaderTap.Next, readerTapAction(860f, 900f, horizontal = true, rightToLeft = false))
    }

    @Test
    fun `right edge goes back in a right-to-left manga`() {
        assertEquals(ReaderTap.Previous, readerTapAction(860f, 900f, horizontal = true, rightToLeft = true))
    }

    @Test
    fun `left edge goes forward in a right-to-left manga`() {
        assertEquals(ReaderTap.Next, readerTapAction(20f, 900f, horizontal = true, rightToLeft = true))
    }

    @Test
    fun `the middle always keeps the chrome`() {
        assertEquals(ReaderTap.Controls, readerTapAction(450f, 900f, horizontal = true, rightToLeft = false))
        assertEquals(ReaderTap.Controls, readerTapAction(450f, 900f, horizontal = true, rightToLeft = true))
    }

    @Test
    fun `vertical reading does not invent page turns`() {
        assertEquals(ReaderTap.Controls, readerTapAction(10f, 900f, horizontal = false, rightToLeft = false))
    }

    @Test
    fun `jump converts a page number and clamps to the chapter`() {
        assertEquals(0, readerJumpPage(1, 20))
        assertEquals(19, readerJumpPage(20, 20))
        assertEquals(19, readerJumpPage(99, 20))
        assertEquals(0, readerJumpPage(0, 20))
        assertEquals(0, readerJumpPage(5, 0))
    }
}
