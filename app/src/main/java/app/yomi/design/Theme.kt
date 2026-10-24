package app.yomi.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/*
 * Yomi's palette is ink-first: the reader is a dark surface for artwork, so dark
 * is the default and light is the exception. The accent (ember) is the only hue
 * that belongs to the product; status hues are fixed and contrast-checked, because
 * a warning that changes colour with the user's theme stops being a warning.
 */
private val Ink = androidx.compose.ui.graphics.Color(0xFF0B0C0F)
private val InkRaised = androidx.compose.ui.graphics.Color(0xFF101319)
private val InkContainer = androidx.compose.ui.graphics.Color(0xFF161A22)
private val InkLine = androidx.compose.ui.graphics.Color(0xFF2A2F3A)
private val Paper = androidx.compose.ui.graphics.Color(0xFFE9EAEE)
private val PaperMuted = androidx.compose.ui.graphics.Color(0xFFA7ABB7)
private val Ember = androidx.compose.ui.graphics.Color(0xFFFF7A45)
private val EmberDeep = androidx.compose.ui.graphics.Color(0xFFC2410C)

private val DarkScheme = darkColorScheme(
    primary = Ember,
    onPrimary = androidx.compose.ui.graphics.Color(0xFF1B0A04),
    primaryContainer = androidx.compose.ui.graphics.Color(0xFF3A1A0C),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFFFFD9C7),
    secondary = androidx.compose.ui.graphics.Color(0xFF9DB2CE),
    onSecondary = Ink,
    tertiary = androidx.compose.ui.graphics.Color(0xFF9BD9B4),
    background = Ink,
    onBackground = Paper,
    surface = InkRaised,
    onSurface = Paper,
    surfaceVariant = InkContainer,
    onSurfaceVariant = PaperMuted,
    outline = InkLine,
    outlineVariant = androidx.compose.ui.graphics.Color(0xFF232833),
    error = androidx.compose.ui.graphics.Color(0xFFFF9A90),
    onError = androidx.compose.ui.graphics.Color(0xFF3B0A06),
)

private val LightScheme = lightColorScheme(
    primary = EmberDeep,
    onPrimary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    primaryContainer = androidx.compose.ui.graphics.Color(0xFFFFE3D6),
    onPrimaryContainer = androidx.compose.ui.graphics.Color(0xFF3B1204),
    secondary = androidx.compose.ui.graphics.Color(0xFF3C5068),
    onSecondary = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    background = androidx.compose.ui.graphics.Color(0xFFF7F7F9),
    onBackground = androidx.compose.ui.graphics.Color(0xFF12141A),
    surface = androidx.compose.ui.graphics.Color(0xFFFFFFFF),
    onSurface = androidx.compose.ui.graphics.Color(0xFF12141A),
    surfaceVariant = androidx.compose.ui.graphics.Color(0xFFEFF0F4),
    onSurfaceVariant = androidx.compose.ui.graphics.Color(0xFF5C616D),
    outline = androidx.compose.ui.graphics.Color(0xFFD6D8E0),
    outlineVariant = androidx.compose.ui.graphics.Color(0xFFE4E6EC),
    error = androidx.compose.ui.graphics.Color(0xFF9A1B1B),
)

private val YomiShapes = Shapes(
    extraSmall = RoundedCornerShape(YRadius.control),
    small = RoundedCornerShape(YRadius.control),
    medium = RoundedCornerShape(YRadius.card),
    large = RoundedCornerShape(YRadius.sheet),
    extraLarge = RoundedCornerShape(YRadius.sheet),
)

/**
 * Material's scale with the display slots tightened. Sizes and line-heights are
 * Material's own — they are tuned for reading distance; what changes is weight
 * and tracking, which is what makes a title read as a masthead rather than a label.
 */
private val YomiTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 57.sp, lineHeight = 62.sp, letterSpacing = (-1).sp),
    displayMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 45.sp, lineHeight = 50.sp, letterSpacing = (-0.75).sp),
    displaySmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 42.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.25).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.1.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp, letterSpacing = 0.4.sp),
)

@Composable
fun YomiTheme(
    // Yomi is ink-first. The light scheme is kept for a future explicit theme
    // control, but it is not selected by the system yet: the welcome splash and
    // guide hero are fixed dark surfaces, and mixing them with a light scheme
    // would put dark text on a dark backdrop on a phone set to light mode.
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkScheme else LightScheme,
        typography = YomiTypography,
        shapes = YomiShapes,
        content = content,
    )
}
