package app.yomi.design

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import kotlin.math.roundToInt

/**
 * Motion, in one place.
 *
 * docs/UI_MOTION_SPEC.md is the contract: nothing over 400ms, no layout size
 * animated, and every duration collapses to zero when the system asks for no
 * animation. That last rule is why durations never come from a literal in a
 * screen — they come through [yMillis], which cannot be bypassed by accident.
 */

/** The system's animator duration scale, exposed to the whole tree. */
val LocalMotionScale = compositionLocalOf { 1f }

/**
 * `Settings.Global.ANIMATOR_DURATION_SCALE`: 0 means the person turned animation
 * off in developer options or through an accessibility service. Read once at
 * startup — the setting does not change under a running activity.
 */
fun systemMotionScale(context: Context): Float = runCatching {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    )
}.getOrDefault(1f)
    .takeIf { it.isFinite() }
    ?.coerceIn(0f, 2f)
    ?: 1f

/**
 * The duration rule itself, without a composition: zero scale means zero motion,
 * and a slowed-down system cannot push a transition past [YMotion.ceiling].
 *
 * Split out so the rule is a unit test rather than a claim about a lambda.
 */
fun scaledMillis(base: Int, scale: Float): Int {
    // A NaN scale is not a slow animation: roundToInt() would throw on it, so it
    // is folded into "no motion" rather than crashing a transition.
    if (!scale.isFinite() || scale <= 0f) return 0
    return (base * scale).roundToInt().coerceIn(0, YMotion.ceiling)
}

/** Scales one token duration by the system preference. */
@Composable
fun yMillis(base: Int): Int = scaledMillis(base, LocalMotionScale.current)

/**
 * The press response every tappable surface shares: 2% smaller while held, then
 * back. Paired with the normal ripple, so a tap still feels acknowledged even
 * before the animation finishes, and kept to [YMotion.quick] so it reads as
 * response rather than as a bounce.
 *
 * Does not replace the screen's own semantics: [onClickLabel] and [role] are
 * forwarded, and a disabled control stays disabled.
 */
@Composable
fun Modifier.yPressable(
    enabled: Boolean = true,
    role: Role = Role.Button,
    onClickLabel: String? = null,
    onClick: () -> Unit,
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) YMotion.pressScale else 1f,
        animationSpec = tween(yMillis(YMotion.quick)),
        label = "yomi-press",
    )
    return this
        .scale(scale)
        .clickable(
            interactionSource = interaction,
            indication = LocalIndication.current,
            enabled = enabled,
            role = role,
            onClickLabel = onClickLabel,
            onClick = onClick,
        )
}
