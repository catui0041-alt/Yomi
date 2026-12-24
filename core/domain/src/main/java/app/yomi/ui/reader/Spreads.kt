package app.yomi.ui.reader

/**
 * How pages pair when two are shown at once.
 *
 * A spread is a visible unit, and progress must be recorded at the last page of
 * the unit: recording the first page would leave the final spread one page short
 * of "read", so the chapter could never complete.
 */
data class Spread(val pages: IntRange) {
    val first: Int get() = pages.first
    val last: Int get() = pages.last
    val size: Int get() = pages.count()
}

/**
 * Pairs pages: the cover stands alone, then every two pages share a screen.
 *
 * `firstPageAlone = false` is the western single-cover layout, kept as a
 * parameter because the right answer depends on the source, not on us.
 */
fun spreads(pageCount: Int, firstPageAlone: Boolean = true): List<Spread> {
    if (pageCount <= 0) return emptyList()

    val result = mutableListOf<Spread>()
    var index = 0
    if (firstPageAlone && pageCount > 1) {
        result += Spread(0..0)
        index = 1
    }
    while (index < pageCount) {
        result += Spread(index..minOf(index + 1, pageCount - 1))
        index += 2
    }
    return result
}

/**
 * The spread that contains [page]. A saved page outside the list (a chapter
 * replaced by a shorter scan) falls back to the last spread rather than page one,
 * so the reader stays near where it was.
 */
fun spreadIndexForPage(page: Int, spreads: List<Spread>): Int {
    if (spreads.isEmpty()) return 0
    val target = page.coerceAtLeast(0)
    val found = spreads.indexOfFirst { target in it.pages }
    return if (found >= 0) found else spreads.lastIndex
}

/**
 * Page indices in left-to-right order for one spread. In RTL the earlier page
 * belongs on the right, so the list is reversed before layout.
 */
fun displayOrder(spread: Spread, rightToLeft: Boolean): List<Int> =
    spread.pages.toList().let { if (rightToLeft) it.reversed() else it }
