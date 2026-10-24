package app.yomi.ui.history

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yomi.Graph
import app.yomi.data.MangaEntity
import app.yomi.design.YEmptyState
import app.yomi.design.YRadius
import app.yomi.design.YRule
import app.yomi.design.YSpace
import app.yomi.design.YTopBar
import coil.compose.AsyncImage

/**
 * What was actually read, newest first.
 *
 * Ordered by `lastReadAt`, not by shelf membership: a title removed from the
 * library but still being read is still history, and pretending otherwise would
 * make "continue" lie.
 */
@Composable
fun HistoryScreen(onOpen: (Long) -> Unit) {
    val history by Graph.library.observeHistory().collectAsState(initial = emptyList())

    LazyColumn(
        contentPadding = PaddingValues(
            start = YSpace.gutter,
            end = YSpace.gutter,
            bottom = YSpace.pageBottom,
        ),
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        item {
            YTopBar(
                title = "History",
                subtitle = when (history.size) {
                    0 -> "Nothing read yet"
                    1 -> "1 title"
                    else -> "${history.size} titles"
                },
            )
        }

        if (history.isEmpty()) {
            item {
                YEmptyState(
                    title = "No reading history yet",
                    body = "Open a chapter and this page remembers where you stopped, " +
                        "even for titles that are not in the library.",
                )
            }
        } else {
            items(history, key = { it.id }) { manga ->
                HistoryRow(manga = manga, onClick = { onOpen(manga.id) })
                YRule()
            }
        }
    }
}

@Composable
private fun HistoryRow(manga: MangaEntity, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = YSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = manga.coverUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(width = 56.dp, height = 76.dp)
                .clip(RoundedCornerShape(YRadius.control))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.width(YSpace.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = manga.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = lastReadLabel(manga.lastReadAt),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun lastReadLabel(then: Long): String {
    if (then <= 0L) return "Not read yet"
    val relative = DateUtils.getRelativeTimeSpanString(
        then,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
    ).toString()
    return "Last read $relative"
}

