package app.yomi.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.yomi.R
import kotlinx.coroutines.delay

/**
 * The Yomi mark: a reading strip, three lines of a page, and an ember dot where
 * the reader stopped. It is drawn from primitives, so the splash can animate it
 * without shipping a second asset or a lottie runtime.
 */
@Composable
fun YMark(
    modifier: Modifier = Modifier,
    progress: Float = 1f,
    ink: Color = Color(0xFF0B0C0F),
    paper: Color = Color(0xFFF4F5F7),
    ember: Color = Color(0xFFFF7A45),
) {
    Canvas(modifier = modifier) {
        val side = size.minDimension
        val width = side * 0.50f
        val height = side * 0.72f
        val left = (size.width - width) / 2f
        val top = (size.height - height) / 2f
        val p = progress.coerceIn(0f, 1f)

        val bodyWidth = width * (0.70f + 0.30f * p)
        val bodyLeft = left + (width - bodyWidth) / 2f
        drawRoundRect(
            color = paper.copy(alpha = p),
            topLeft = Offset(bodyLeft, top),
            size = Size(bodyWidth, height),
            cornerRadius = CornerRadius(side * 0.075f),
        )

        val lineLeft = bodyLeft + bodyWidth * 0.20f
        val lineWidth = bodyWidth * 0.60f
        listOf(0.30f, 0.46f, 0.60f).forEachIndexed { index, fraction ->
            drawLine(
                color = ink.copy(alpha = p),
                start = Offset(lineLeft, top + height * fraction),
                end = Offset(lineLeft + lineWidth * (if (index == 1) 0.68f else 1f), top + height * fraction),
                strokeWidth = side * 0.026f,
                cap = StrokeCap.Round,
            )
        }

        drawCircle(
            color = ember.copy(alpha = p),
            radius = side * 0.072f * p,
            center = Offset(left + width * 0.64f, top + height * 0.78f),
        )
    }
}

/** Mark plus wordmark, kept for the splash and any future branded surface. */
@Composable
fun YBrandLockup(modifier: Modifier = Modifier, showArabic: Boolean = true) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        YMark(modifier = Modifier.size(68.dp))
        Spacer(Modifier.height(YSpace.md))
        Text(
            text = "YOMI",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            letterSpacing = 6.sp,
        )
        if (showArabic) {
            Text(
                text = "يامي",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/**
 * A short, branded hand-off from the system splash to the first real screen.
 * It never waits for data: the hold is choreography, and the first screen mounts
 * as the overlay leaves.
 */
@Composable
fun YomiSplash(modifier: Modifier = Modifier) {
    val reveal = remember { Animatable(0f) }
    val lift = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        reveal.animateTo(1f, tween(durationMillis = 360, easing = FastOutSlowInEasing))
        lift.animateTo(1f, tween(durationMillis = 180, easing = FastOutSlowInEasing))
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF2A160E),
                        Color(0xFF121015),
                        Color(0xFF0B0C0F),
                    ),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height * 0.43f)
            repeat(3) { index ->
                val radius = size.minDimension * (0.22f + index * 0.11f)
                drawCircle(
                    color = Color(0xFFFF7A45).copy(alpha = 0.06f - index * 0.014f),
                    radius = radius,
                    center = center,
                    style = Stroke(width = 1.5f),
                )
            }
            drawCircle(
                color = Color(0xFFFF7A45).copy(alpha = 0.20f * lift.value),
                radius = size.minDimension * 0.30f,
                center = center,
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            YMark(
                modifier = Modifier.size(104.dp),
                progress = reveal.value,
            )
            Spacer(Modifier.height(YSpace.xl))
            Text(
                text = "YOMI",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 10.sp,
                color = Color(0xFFF4F5F7).copy(alpha = reveal.value),
            )
            Spacer(Modifier.height(YSpace.xs))
            Text(
                text = stringResource(R.string.app_tagline),
                style = MaterialTheme.typography.bodyLarge,
                color = Color(0xFFA7ABB7).copy(alpha = lift.value),
            )
        }
    }
}

/** A one-shot pause so the splash reads as intentional, not as a slow launch. */
suspend fun splashHold() {
    delay(720)
}
