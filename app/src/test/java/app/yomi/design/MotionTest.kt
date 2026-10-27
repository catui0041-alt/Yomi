package app.yomi.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The motion contract from docs/UI_MOTION_SPEC.md, as assertions.
 *
 * These are the rules a screen can break by writing a literal duration: that
 * motion disappears when the system asks it to, and that no transition outlives
 * the ceiling. Everything else about animation needs a device to judge.
 */
class MotionTest {

    @Test
    fun `zero system scale means zero duration`() {
        assertEquals(0, scaledMillis(YMotion.deliberate, 0f))
        assertEquals(0, scaledMillis(YMotion.standard, 0f))
        assertEquals(0, scaledMillis(YMotion.quick, 0f))
    }

    @Test
    fun `negative or broken scale is treated as no motion, never as a negative duration`() {
        // A malformed preference must not yield a negative tween, which would
        // crash the animation rather than disable it.
        assertEquals(0, scaledMillis(YMotion.standard, -1f))
        assertEquals(0, scaledMillis(YMotion.standard, Float.NaN))
    }

    @Test
    fun `normal scale keeps the token durations exact`() {
        assertEquals(YMotion.quick, scaledMillis(YMotion.quick, 1f))
        assertEquals(YMotion.standard, scaledMillis(YMotion.standard, 1f))
        assertEquals(YMotion.deliberate, scaledMillis(YMotion.deliberate, 1f))
    }

    @Test
    fun `a slowed system still cannot exceed the ceiling`() {
        // Developer options allow 2x. The deliberate splash would become 720ms;
        // the ceiling decides instead.
        assertEquals(YMotion.ceiling, scaledMillis(YMotion.deliberate, 2f))
        assertEquals(YMotion.ceiling, scaledMillis(YMotion.standard, 4f))
    }

    @Test
    fun `no token is above the ceiling on its own`() {
        val tokens = listOf(YMotion.quick, YMotion.standard, YMotion.deliberate)
        tokens.forEach { base ->
            val scaled = scaledMillis(base, 1f)
            assertEquals(base, scaled)
            assertTrue(
                "token $base exceeds the ${YMotion.ceiling}ms ceiling",
                scaled <= YMotion.ceiling,
            )
        }
    }

    @Test
    fun `press scale is a visible shrink but never a collapse`() {
        assertTrue("press scale must shrink", YMotion.pressScale < 1f)
        assertTrue("press scale must stay subtle", YMotion.pressScale > 0.9f)
    }
}
