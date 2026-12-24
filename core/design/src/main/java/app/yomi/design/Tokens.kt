/*
 * Yomi — design tokens.
 *
 * One scale, one name per idea. A screen that writes 16.dp for a gutter is a bug:
 * that is how two neighbouring cards start disagreeing about how soft the app is.
 */
package app.yomi.design

import androidx.compose.ui.unit.dp

object YSpace {
    val hairline = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    /** Horizontal page padding, every scrollable body. */
    val gutter = 20.dp

    /** Vertical gap between two sections. */
    val section = 28.dp

    /** Clearance so the floating navigation never covers the last row. */
    val pageBottom = 136.dp

    /** How far a pushed screen rises on entry. Small on purpose: 8dp, not a slide. */
    val enterOffset = 8.dp
}

object YRadius {
    val control = 14.dp
    val card = 20.dp
    val sheet = 28.dp
    val pill = 100.dp
}

object YSize {
    /** Accessibility floor for anything clickable. Never go below this. */
    val touchTarget = 48.dp
    val topBar = 60.dp
    val bottomBar = 64.dp
    /** Width of each destination in the floating navigation dock. */
    val bottomBarItem = 58.dp
    val coverWidth = 108.dp
    val coverHeight = 156.dp
    val readerBar = 52.dp
}

object YMotion {
    const val quick = 150
    const val standard = 240
    const val deliberate = 360

    /** How much a held card shrinks. Visible, never a bounce. */
    const val pressScale = 0.98f

    /** Hard ceiling for any duration, even one scaled up by a system preference. */
    const val ceiling = 400
}

/**
 * Semantic tone. Tone is never the only carrier of meaning: every component that
 * renders a tone also renders a label.
 */
enum class YTone { Neutral, Accent, Positive, Caution, Critical }
