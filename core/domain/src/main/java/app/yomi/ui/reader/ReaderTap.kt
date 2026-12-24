package app.yomi.ui.reader

/** What a tap in the reading surface means. */
enum class ReaderTap { Previous, Controls, Next }

/**
 * Maps a horizontal tap to an action. The left third is "back" in a left-to-right
 * book and "forward" in a right-to-left one; the middle always belongs to the
 * chrome. Kept pure so the RTL rule is tested without a device.
 */
/**
 * Converts a 1-based page chosen in the jump sheet into a 0-based page index.
 * Clamping here keeps a stale slider value (a shorter chapter replaced the scan)
 * from sending the pager past its end.
 */
fun readerJumpPage(page: Int, pageCount: Int): Int =
    if (pageCount <= 0) 0 else page.coerceIn(1, pageCount) - 1

fun readerTapAction(
    x: Float,
    width: Float,
    horizontal: Boolean,
    rightToLeft: Boolean,
): ReaderTap {
    if (!horizontal || width <= 0f) return ReaderTap.Controls
    val fraction = (x / width).coerceIn(0f, 1f)
    return when {
        fraction < 0.34f -> if (rightToLeft) ReaderTap.Next else ReaderTap.Previous
        fraction > 0.66f -> if (rightToLeft) ReaderTap.Previous else ReaderTap.Next
        else -> ReaderTap.Controls
    }
}
