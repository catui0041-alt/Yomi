package app.yomi.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How a chapter is laid out.
 *
 * Direction is a property of the chapter, not of the interface: an Arabic reader
 * may still open a Japanese manga right-to-left while the app stays LTR. Keeping
 * it in the reader (not in the locale) is what makes that possible.
 */
enum class ReadingDirection { Vertical, LeftToRight, RightToLeft }

/** The surface behind the pages. Black is for OLED, paper is for daylight. */
enum class ReaderBackground { Black, Ink, Paper }

data class ReaderSettings(
    val direction: ReadingDirection = ReadingDirection.Vertical,
    /** Remembered so the one-tap vertical/horizontal toggle never loses the user's RTL choice. */
    val lastHorizontal: ReadingDirection = ReadingDirection.RightToLeft,
    val twoPagesInLandscape: Boolean = true,
    val pageGapDp: Int = 0,
    val background: ReaderBackground = ReaderBackground.Black,
) {
    val horizontal: Boolean get() = direction != ReadingDirection.Vertical
    val rightToLeft: Boolean get() = direction == ReadingDirection.RightToLeft
}

/** The top-bar toggle: vertical ⇄ the last horizontal direction the user chose. */
fun ReaderSettings.toggleDirection(): ReaderSettings = copy(
    direction = if (horizontal) ReadingDirection.Vertical else lastHorizontal,
)

/**
 * Picking a horizontal direction remembers it; picking vertical leaves the memory
 * alone. Otherwise every trip through webtoon mode would reset a manga reader to LTR.
 */
fun ReaderSettings.selectDirection(next: ReadingDirection): ReaderSettings =
    if (next == ReadingDirection.Vertical) {
        copy(direction = next)
    } else {
        copy(direction = next, lastHorizontal = next)
    }

/**
 * Reader preferences live outside Room on purpose: they are device display
 * choices, not library facts, and they must be readable before the first frame
 * (a saved RTL chapter should never flash in LTR first).
 */
class ReaderSettingsStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<ReaderSettings> = _settings.asStateFlow()

    fun update(transform: (ReaderSettings) -> ReaderSettings) {
        val next = transform(_settings.value)
        if (next == _settings.value) return
        _settings.value = next
        prefs.edit()
            .putString(KEY_DIRECTION, next.direction.name)
            .putString(KEY_LAST_HORIZONTAL, next.lastHorizontal.name)
            .putBoolean(KEY_TWO_PAGES, next.twoPagesInLandscape)
            .putInt(KEY_GAP, next.pageGapDp)
            .putString(KEY_BACKGROUND, next.background.name)
            .apply()
    }

    private fun read(): ReaderSettings {
        val defaults = ReaderSettings()
        return ReaderSettings(
            direction = prefs.getString(KEY_DIRECTION, null).toDirection(defaults.direction),
            lastHorizontal = prefs.getString(KEY_LAST_HORIZONTAL, null)
                .toHorizontal(defaults.lastHorizontal),
            twoPagesInLandscape = prefs.getBoolean(KEY_TWO_PAGES, defaults.twoPagesInLandscape),
            pageGapDp = prefs.getInt(KEY_GAP, defaults.pageGapDp)
                .coerceIn(0, MAX_PAGE_GAP_DP),
            background = prefs.getString(KEY_BACKGROUND, null).toBackground(defaults.background),
        )
    }

    private fun String?.toDirection(fallback: ReadingDirection): ReadingDirection =
        ReadingDirection.entries.firstOrNull { it.name == this } ?: fallback

    private fun String?.toHorizontal(fallback: ReadingDirection): ReadingDirection =
        toDirection(fallback).takeIf { it != ReadingDirection.Vertical } ?: fallback

    private fun String?.toBackground(fallback: ReaderBackground): ReaderBackground =
        ReaderBackground.entries.firstOrNull { it.name == this } ?: fallback

    companion object {
        const val MAX_PAGE_GAP_DP = 24

        private const val FILE = "reader_settings"
        private const val KEY_DIRECTION = "direction"
        private const val KEY_LAST_HORIZONTAL = "last_horizontal"
        private const val KEY_TWO_PAGES = "two_pages"
        private const val KEY_GAP = "gap"
        private const val KEY_BACKGROUND = "background"
    }
}
