package app.yomi.ui.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderZoomTest {

    private val fullPage = ReaderZoomFrame(
        viewportWidth = 1000f,
        viewportHeight = 2000f,
        contentWidth = 1000f,
        contentHeight = 2000f,
    )

    @Test
    fun `scale is clamped to the supported range`() {
        val tooFar = applyReaderZoom(
            state = ReaderZoom(scale = 3f),
            zoomChange = 2f,
            panX = 0f,
            panY = 0f,
            centroidX = 500f,
            centroidY = 1000f,
            frame = fullPage,
        )
        val tooSmall = applyReaderZoom(
            state = ReaderZoom(scale = 2f),
            zoomChange = 0.1f,
            panX = 0f,
            panY = 0f,
            centroidX = 500f,
            centroidY = 1000f,
            frame = fullPage,
        )

        assertEquals(READER_MAX_ZOOM, tooFar.scale, 0.001f)
        assertEquals(ReaderZoom(), tooSmall)
    }

    @Test
    fun `zoom keeps the point under the fingers`() {
        val result = applyReaderZoom(
            state = ReaderZoom(),
            zoomChange = 2f,
            panX = 0f,
            panY = 0f,
            centroidX = 750f,
            centroidY = 1000f,
            frame = fullPage,
        )

        assertEquals(2f, result.scale, 0.001f)
        assertEquals(-250f, result.offsetX, 0.001f)
        assertEquals(0f, result.offsetY, 0.001f)
    }

    @Test
    fun `panning is clamped to the fitted page`() {
        val zoomed = applyReaderZoom(
            state = ReaderZoom(),
            zoomChange = 2f,
            panX = 0f,
            panY = 0f,
            centroidX = 500f,
            centroidY = 1000f,
            frame = fullPage,
        )
        val panned = applyReaderZoom(
            state = zoomed,
            zoomChange = 1f,
            panX = 5_000f,
            panY = -5_000f,
            centroidX = 500f,
            centroidY = 1000f,
            frame = fullPage,
        )

        assertEquals(500f, panned.offsetX, 0.001f)
        assertEquals(-1_000f, panned.offsetY, 0.001f)
    }

    @Test
    fun `a page narrower than the viewport cannot pan sideways`() {
        val portrait = ReaderZoomFrame(
            viewportWidth = 1000f,
            viewportHeight = 2000f,
            contentWidth = 500f,
            contentHeight = 2000f,
        )
        val zoomed = applyReaderZoom(
            state = ReaderZoom(),
            zoomChange = 2f,
            panX = 0f,
            panY = 0f,
            centroidX = 500f,
            centroidY = 1000f,
            frame = portrait,
        )
        val panned = applyReaderZoom(
            state = zoomed,
            zoomChange = 1f,
            panX = 300f,
            panY = 0f,
            centroidX = 500f,
            centroidY = 1000f,
            frame = portrait,
        )

        assertEquals(0f, panned.offsetX, 0.001f)
    }

    @Test
    fun `a decoded image is fitted without changing its aspect ratio`() {
        assertEquals(500f to 1000f, fittedSize(1000f, 2000f, 500f, 2000f))
        assertNull(fittedSize(0f, 0f, 500f, 2000f))
    }

    @Test
    fun `a viewport change pulls the offsets back inside the page`() {
        val result = clampReaderZoom(
            state = ReaderZoom(scale = 2f, offsetX = 800f, offsetY = -1_500f),
            frame = fullPage,
        )

        assertEquals(500f, result.offsetX, 0.001f)
        assertEquals(-1_000f, result.offsetY, 0.001f)
    }

    @Test
    fun `the fit scale always recentres and drops the pan`() {
        val result = applyReaderZoom(
            state = ReaderZoom(scale = 2f, offsetX = 120f, offsetY = -80f),
            zoomChange = 0.5f,
            panX = 0f,
            panY = 0f,
            centroidX = 500f,
            centroidY = 1000f,
            frame = fullPage,
        )

        assertEquals(ReaderZoom(), result)
    }
}
