package app.yomi.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

enum class YActionStyle { Primary, Tonal, Quiet }

/**
 * The three actions a screen is allowed to have: the one that moves forward,
 * the one that offers an alternative, and the one that leaves. Shape and height
 * are fixed so two screens cannot disagree about how big a tap target is.
 */
@Composable
fun YActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    style: YActionStyle = YActionStyle.Primary,
    enabled: Boolean = true,
    loading: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val (background, content, border) = when (style) {
        YActionStyle.Primary -> Triple(scheme.primary, scheme.onPrimary, Color.Transparent)
        YActionStyle.Tonal -> Triple(scheme.surfaceVariant, scheme.onSurface, scheme.outlineVariant)
        YActionStyle.Quiet -> Triple(Color.Transparent, scheme.onSurfaceVariant, Color.Transparent)
    }
    val shape = RoundedCornerShape(YRadius.pill)
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 54.dp)
            .clip(shape)
            .background(if (enabled) background else background.copy(alpha = 0.38f), shape)
            .then(
                if (border != Color.Transparent) {
                    Modifier.border(1.dp, border, shape)
                } else {
                    Modifier
                },
            )
            .clickable(enabled = enabled && !loading, role = Role.Button, onClick = onClick)
            .padding(horizontal = YSpace.xl, vertical = YSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = content,
            )
            Spacer(Modifier.width(YSpace.sm))
        } else if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(YSpace.sm))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) content else content.copy(alpha = 0.55f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A small state label. Tone is never the only signal; the text says the state. */
@Composable
fun YBadge(
    text: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = if (accent) scheme.primary else scheme.onSurfaceVariant,
        modifier = modifier
            .clip(RoundedCornerShape(YRadius.pill))
            .background(
                if (accent) scheme.primary.copy(alpha = 0.14f) else scheme.surfaceVariant,
            )
            .padding(horizontal = YSpace.sm, vertical = YSpace.xs),
    )
}
