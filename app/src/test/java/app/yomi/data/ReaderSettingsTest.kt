package app.yomi.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderSettingsTest {

    @Test
    fun `default is vertical reading`() {
        val settings = ReaderSettings()

        assertFalse(settings.horizontal)
        assertFalse(settings.rightToLeft)
    }

    @Test
    fun `toggling from vertical opens the remembered horizontal direction`() {
        val settings = ReaderSettings(lastHorizontal = ReadingDirection.RightToLeft)

        val toggled = settings.toggleDirection()

        assertEquals(ReadingDirection.RightToLeft, toggled.direction)
        assertTrue(toggled.rightToLeft)
    }

    @Test
    fun `choosing LTR is remembered for the next toggle`() {
        val settings = ReaderSettings().selectDirection(ReadingDirection.LeftToRight)

        assertEquals(ReadingDirection.LeftToRight, settings.direction)
        assertEquals(ReadingDirection.Vertical, settings.toggleDirection().direction)

        val back = settings.toggleDirection().toggleDirection()
        assertEquals(ReadingDirection.LeftToRight, back.direction)
        assertTrue(back.horizontal)
    }

    @Test
    fun `switching back to vertical does not forget the horizontal choice`() {
        val chosen = ReaderSettings().selectDirection(ReadingDirection.RightToLeft)
        val vertical = chosen.selectDirection(ReadingDirection.Vertical)

        assertEquals(ReadingDirection.Vertical, vertical.direction)
        assertEquals(ReadingDirection.RightToLeft, vertical.lastHorizontal)
        assertEquals(ReadingDirection.RightToLeft, vertical.toggleDirection().direction)
    }

    @Test
    fun `toggling while horizontal returns to vertical`() {
        val horizontal = ReaderSettings(direction = ReadingDirection.RightToLeft)

        val vertical = horizontal.toggleDirection()

        assertEquals(ReadingDirection.Vertical, vertical.direction)
        assertEquals(ReadingDirection.RightToLeft, vertical.lastHorizontal)
    }
}
