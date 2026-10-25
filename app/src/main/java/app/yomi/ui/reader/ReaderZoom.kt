package app.yomi.ui.reader

import kotlin.math.min

/**
 * Zoom and pan for one reader page.
 *
 * The image is first fitted inside its frame with [androidx.compose.ui.layout.ContentScale.Fit];
 * [scale] is applied on top of that fit. Offsets are pixels from the fitted page's centre, so a
 * page that does not fill the frame cannot be dragged into the empty margin.
 */
internal data class ReaderZoom(
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
)

internal const val READER_MIN_ZOOM = 1f
internal const val READER_MAX_ZOOM = 4f

/**
 * The frame a page is drawn into and the image's intrinsic size.
 *
 * [contentWidth]/[contentHeight] are zero until the image has decoded. In that case the viewport
 * is used as the content, which still gives sane pan limits instead of a frozen page.
 */
internal data class ReaderZoomFrame(
    val viewportWidth: Float,
    val viewportHeight: Float,
    val contentWidth: Float = 0f,
    val contentHeight: Float = 0f,
) {
    private val fitted: Pair<Float, Float>? =
        fittedSize(contentWidth, contentHeight, viewportWidth, viewportHeight)

    fun panLimitX(scale: Float): Float =
        panLimit(fitted?.first ?: viewportWidth, viewportWidth, scale)

    fun panLimitY(scale: Float): Float =
        panLimit(fitted?.second ?: viewportHeight, viewportHeight, scale)
}

private fun panLimit(displayed: Float, viewport: Float, scale: Float): Float =
    ((displayed * scale) - viewport).coerceAtLeast(0f) / 2f

/** Size of [contentWidth] x [contentHeight] after a centre Fit into the viewport. */
internal fun fittedSize(
    contentWidth: Float,
    contentHeight: Float,
    viewportWidth: Float,
    viewportHeight: Float,
): Pair<Float, Float>? {
    if (
        !contentWidth.isFinite() || !contentHeight.isFinite() ||
        !viewportWidth.isFinite() || !viewportHeight.isFinite() ||
        contentWidth <= 0f || contentHeight <= 0f ||
        viewportWidth <= 0f || viewportHeight <= 0f
    ) {
        return null
    }
    val factor = min(viewportWidth / contentWidth, viewportHeight / contentHeight)
    return contentWidth * factor to contentHeight * factor
}

/**
 * Applies one gesture delta.
 *
 * Zooming keeps the content point under [centroidX]/[centroidY] in place, then the pan delta is
 * added. Both axes are clamped to the fitted page, so a zoomed-out page never shows a blank edge.
 * Going back to 1x recentres the page immediately.
 */
internal fun applyReaderZoom(
    state: ReaderZoom,
    zoomChange: Float,
    panX: Float,
    panY: Float,
    centroidX: Float,
    centroidY: Float,
    frame: ReaderZoomFrame,
): ReaderZoom {
    val previous = state.scale.coerceIn(READER_MIN_ZOOM, READER_MAX_ZOOM)
    val next = (previous * zoomChange).coerceIn(READER_MIN_ZOOM, READER_MAX_ZOOM)
    if (next <= READER_MIN_ZOOM) return ReaderZoom()

    val ratio = next / previous
    val centerX = frame.viewportWidth / 2f
    val centerY = frame.viewportHeight / 2f
    val x = (1f - ratio) * (centroidX - centerX) + ratio * state.offsetX + panX
    val y = (1f - ratio) * (centroidY - centerY) + ratio * state.offsetY + panY
    val limitX = frame.panLimitX(next)
    val limitY = frame.panLimitY(next)
    return ReaderZoom(
        scale = next,
        offsetX = x.coerceIn(-limitX, limitX),
        offsetY = y.coerceIn(-limitY, limitY),
    )
}

/** Re-applies the bounds after the viewport or the decoded image size changes. */
internal fun clampReaderZoom(state: ReaderZoom, frame: ReaderZoomFrame): ReaderZoom {
    val scale = state.scale.coerceIn(READER_MIN_ZOOM, READER_MAX_ZOOM)
    if (scale <= READER_MIN_ZOOM) return ReaderZoom()
    val limitX = frame.panLimitX(scale)
    val limitY = frame.panLimitY(scale)
    return ReaderZoom(
        scale = scale,
        offsetX = state.offsetX.coerceIn(-limitX, limitX),
        offsetY = state.offsetY.coerceIn(-limitY, limitY),
    )
}
