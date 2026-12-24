package app.yomi.ui.common

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yomi.design.YCover
import app.yomi.design.YProgressBar
import app.yomi.design.YRadius
import app.yomi.design.YSpace
import app.yomi.design.yPressable

/**
 * Cover, title, source, and a progress line. The same card serves the library
 * grid and a search result: a title should not look like a different kind of
 * object depending on which screen produced it.
 */
@OptIn(ExperimentalFoundationApi::class)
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
    /** The localized "new chapters" word, or null when there is nothing new. */
    newBadge: String? = null,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(YRadius.card)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (selected) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                } else {
                    Modifier
                },
            )
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(
                        role = Role.Button,
                        onClick = onClick,
                        onLongClick = onLongClick,
                    )
                } else {
                    Modifier.yPressable(onClick = onClick)
                },
            ),
    ) {
        Box {
            YCover(url = coverUrl, contentDescription = title)
            if (newBadge != null) NewMark(newBadge)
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
            YProgressBar(progress)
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
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MangaRow(
    title: String,
    coverUrl: String?,
    source: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    progressLabel: String? = null,
    progress: Float = 0f,
    favorite: Boolean = false,
    favoriteDescription: String? = null,
    /** The localized "new chapters" word, or null when there is nothing new. */
    newBadge: String? = null,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(YRadius.card)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (selected) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                } else {
                    Modifier
                },
            )
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(
                        role = Role.Button,
                        onClick = onClick,
                        onLongClick = onLongClick,
                    )
                } else {
                    Modifier.yPressable(onClick = onClick)
                },
            )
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
            if (newBadge != null) NewMark(newBadge)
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
                YProgressBar(progress)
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

/**
 * The one element on the shelf allowed to be ember: a title gained chapters since
 * it was last opened. It sits opposite the heart so the two never overlap.
 */
@Composable
private fun BoxScope.NewMark(label: String) {
    Box(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(6.dp)
            .clip(RoundedCornerShape(YRadius.pill))
            .background(MaterialTheme.colorScheme.primary)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimary,
            maxLines = 1,
        )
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
