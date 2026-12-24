package app.yomi.design

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Headers that image requests must replay for a URL.
 *
 * Some remote sources refuse an image without their own User-Agent or Referer.
 * The design layer only paints covers and pages; the app supplies the lookup so
 * this module never learns about sources or networking.
 */
val LocalImageHeaders = staticCompositionLocalOf<(String?) -> Map<String, String>> { { emptyMap() } }
