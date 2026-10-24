package app.yomi.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yomi.design.YCover
import app.yomi.design.YRadius
import app.yomi.design.YSpace

/**
 * Cover, title, source, and a progress line. The same card serves the library
 * grid and a search result: a title should not look like a different kind of
 * object depending on which screen produced it.
 */
@Composable
fun MangaCard(
    title: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
    source: String? = null,
    supporting: String? = null,
    progressLabel: String? = null,
    progress: Float = 0f,
    favorite: Boolean = false,
    favoriteDescription: String? = null,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Box {
            YCover(url = coverUrl, contentDescription = title)
            if (favorite) FavoriteMark(favoriteDescription)
        }
        Spacer(Modifier.height(YSpace.sm))
        if (source != null) {
            Text(
                text = source,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (supporting != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = supporting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (progressLabel != null) {
            Spacer(Modifier.height(YSpace.xs))
            MiniProgress(progress)
            Spacer(Modifier.height(4.dp))
            Text(
                text = progressLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The list form of [MangaCard]: same information, one horizontal row. */
@Composable
fun MangaRow(
    title: String,
    coverUrl: String?,
    source: String,
    supporting: String? = null,
    progressLabel: String? = null,
    progress: Float = 0f,
    favorite: Boolean = false,
    favoriteDescription: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = YSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            YCover(
                url = coverUrl,
                contentDescription = title,
                modifier = Modifier.width(58.dp),
                height = 80.dp,
            )
            if (favorite) FavoriteMark(favoriteDescription)
        }

        Spacer(Modifier.width(YSpace.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = source,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (supporting != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (progressLabel != null) {
                Spacer(Modifier.height(YSpace.xs))
                MiniProgress(progress)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = progressLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A small heart over the cover; quiet enough not to compete with the title. */
@Composable
private fun BoxScope.FavoriteMark(description: String?) {
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(6.dp)
            .size(24.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Favorite,
            contentDescription = description,
            tint = Color(0xFFFF7A8A),
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun MiniProgress(fraction: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .progressSemantics(fraction.coerceIn(0f, 1f))
            .height(3.dp)
            .clip(RoundedCornerShape(YRadius.pill))
            .background(MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(3.dp)
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}
