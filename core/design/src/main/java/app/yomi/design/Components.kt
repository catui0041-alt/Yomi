package app.yomi.design

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest

/** The hairline that separates two layers. Used instead of a shadow, always. */
@Composable
fun YRule(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.outlineVariant) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(color),
    )
}

/** The one card: surface, hairline, radius. No elevation — depth is not a token here. */
@Composable
fun YCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(YRadius.card)
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.surfaceVariant)
            .border(1.dp, scheme.outlineVariant, shape)
            .then(if (onClick != null) Modifier.yPressable(onClick = onClick) else Modifier)
            .padding(YSpace.lg),
        content = content,
    )
}

/** A section heading: a short rule above the name, not a stray column beside it. */
@Composable
fun YSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Spacer(Modifier.height(YSpace.lg))
        Box(
            modifier = Modifier
                .width(28.dp)
                .height(4.dp)
                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
        )
        Spacer(Modifier.height(YSpace.sm))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        if (supporting != null) {
            Spacer(Modifier.height(YSpace.xs))
            Text(
                text = supporting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(YSpace.md))
    }
}

/** Page title, with an optional supporting line and trailing actions. */
@Composable
fun YTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    horizontalPadding: Dp = YSpace.gutter,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(YSize.topBar)
                .padding(horizontal = horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leading != null) {
                Box(modifier = Modifier.width(YSize.touchTarget)) { leading() }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            actions()
        }
        YRule()
    }
}

/**
 * A bare icon action. Always labelled: the icon is the visual, the label is the
 * accessible name, and screen readers get the same sentence a person would say.
 */
@Composable
fun YIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .size(YSize.touchTarget)
            .clip(CircleShape)
            .yPressable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) tint else tint.copy(alpha = 0.38f),
            modifier = Modifier.size(22.dp),
        )
    }
}

/** A destination in the floating navigation. */
data class YNavItem(val label: String, val icon: ImageVector)

/**
 * Floating pill navigation with one selection indicator that slides between
 * items, so the eye reads "the choice moved" instead of "one lamp off, one on".
 */
@Composable
fun YBottomBar(
    items: List<YNavItem>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(YRadius.pill)
    val safeSelected = selected.coerceIn(items.indices)
    val fraction by animateFloatAsState(
        targetValue = safeSelected.toFloat(),
        animationSpec = tween(YMotion.standard),
        label = "yomi-nav",
    )

    Box(
        modifier = modifier
            // Stay centered with a narrow-screen gutter even on a four-item dock.
            .padding(horizontal = YSpace.gutter)
            // The dock measures to its content width, like a floating pill,
            // instead of stretching into a bottom-edge toolbar.
            .navigationBarsPadding()
            // The only bottom gap: 12dp, matching the board's floating dock.
            .padding(bottom = YSpace.md),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                // Width follows the destinations (58dp each) plus the dock's
                // 6dp inner padding on both sides, so it reads as one compact
                // pill instead of a bar stretched to the screen edges.
                .width(YSize.bottomBarItem * items.size.toFloat() + 12.dp)
                .heightIn(min = YSize.bottomBar)
                .background(scheme.surface.copy(alpha = 0.96f), shape)
                .border(1.dp, scheme.outlineVariant, shape)
                .padding(6.dp),
        ) {
            val itemWidth = maxWidth / items.size
            Box(
                modifier = Modifier
                    // offset is start-relative: Compose mirrors it once in RTL.
                    .offset(x = itemWidth * fraction)
                    .testTag("navigation-indicator")
                    .width(itemWidth)
                    .height(YSize.readerBar)
                    .background(scheme.primary.copy(alpha = 0.14f), RoundedCornerShape(YRadius.pill)),
            )
            Row(modifier = Modifier.fillMaxWidth().selectableGroup()) {
                items.forEachIndexed { index, item ->
                    val active = index == safeSelected
                    Column(
                        modifier = Modifier
                            .width(itemWidth)
                            .height(YSize.readerBar)
                            .clip(RoundedCornerShape(YRadius.pill))
                            .selectable(selected = active, role = Role.Tab) { onSelect(index) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = if (active) scheme.primary else scheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) scheme.primary else scheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/** Nothing to show yet — and what to do about it. */
@Composable
fun YEmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = YSpace.gutter),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Outlined.Inbox,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(YSpace.md))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(YSpace.xs))
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(YSpace.md))
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = YSize.touchTarget)
                    .clip(RoundedCornerShape(YRadius.pill))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                    .yPressable(onClick = onAction)
                    .padding(horizontal = YSpace.lg, vertical = YSpace.sm),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/**
 * Reading progress. One implementation, so a card, a row and a resume tile cannot
 * disagree about thickness, track colour or what a screen reader announces.
 * [fraction] is clamped: a chapter that reports 12 of 10 pages is still full.
 */
@Composable
fun YProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 3.dp,
) {
    val target = fraction.coerceIn(0f, 1f)
    // A download climbing 3% at a time should glide, not step. Linear: an eased
    // progress bar lies about how fast the work is actually going.
    val value by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(yMillis(YMotion.standard), easing = LinearEasing),
        label = "yomi-progress",
    )
    val track = MaterialTheme.colorScheme.outlineVariant
    val fill = MaterialTheme.colorScheme.primary
    Box(
        modifier = modifier
            .fillMaxWidth()
            .progressSemantics(target)
            .height(height)
            .clip(RoundedCornerShape(YRadius.pill))
            .background(track),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(value)
                .height(height)
                .background(fill),
        )
    }
}

/** Cover art with a quiet placeholder, so a missing image never looks like a bug. */
@Composable
fun YCover(
    url: String?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    height: androidx.compose.ui.unit.Dp = YSize.coverHeight,
) {
    val placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant)
    val context = LocalContext.current
    val headersFor = LocalImageHeaders.current
    val request = ImageRequest.Builder(context)
        .data(url)
        .apply {
            // Remote covers can be protected by source headers, exactly like
            // their chapter images. The app supplies the lookup.
            headersFor(url).forEach { (name, value) ->
                addHeader(name, value)
            }
        }
        .build()
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(YRadius.control))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            placeholder = placeholder,
            error = placeholder,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().height(height),
        )
    }
}
