package app.yomi.ui.history

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yomi.Graph
import app.yomi.R
import app.yomi.data.ContinueEntry
import app.yomi.design.YEmptyState
import app.yomi.design.YRadius
import app.yomi.design.YRule
import app.yomi.design.YSpace
import app.yomi.design.YTopBar
import coil.compose.AsyncImage

/**
 * What was actually read, newest first, with the chapter that was open — not
 * just the title. A history row that makes someone guess which chapter they
 * stopped in is a log, not a way back into the story.
 */
@Composable
fun HistoryScreen(
    onOpen: (Long) -> Unit,
    onResume: (Long, String) -> Unit,
) {
    val historyFlow by Graph.library.observeContinue(50).collectAsState(initial = null)
    val history = historyFlow.orEmpty()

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
                title = stringResource(R.string.history_title),
                horizontalPadding = 0.dp,
                subtitle = when {
                    historyFlow == null -> stringResource(R.string.history_subtitle_loading)
                    history.isEmpty() -> stringResource(R.string.history_subtitle_none)
                    else -> pluralStringResource(R.plurals.title_count, history.size, history.size)
                },
            )
        }

        if (historyFlow == null) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(YSpace.xxl),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
        } else if (history.isEmpty()) {
            item {
                YEmptyState(
                    title = stringResource(R.string.history_empty_title),
                    body = stringResource(R.string.history_empty_body),
                )
            }
        } else {
            items(history, key = { it.manga.id }) { entry ->
                HistoryRow(
                    entry = entry,
                    onClick = {
                        if (entry.chapterRead) {
                            onOpen(entry.manga.id)
                        } else {
                            onResume(entry.manga.id, entry.chapterUrl)
                        }
                    },
                )
                YRule()
            }
        }
    }
}

@Composable
private fun HistoryRow(entry: ContinueEntry, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = YSpace.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = entry.manga.coverUrl,
            contentDescription = entry.manga.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(width = 58.dp, height = 80.dp)
                .clip(RoundedCornerShape(YRadius.control))
                .background(scheme.surfaceVariant),
        )
        Spacer(Modifier.width(YSpace.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.manga.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = entry.chapterName,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(YSpace.xs))
            Text(
                text = progressLabel(entry),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.primary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = lastReadLabel(entry.manga.lastReadAt),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant.copy(alpha = 0.75f),
            )
        }
    }
}

@Composable
private fun progressLabel(entry: ContinueEntry): String = when {
    entry.chapterRead -> stringResource(R.string.history_finished)
    entry.totalPages > 0 -> stringResource(
        R.string.history_page,
        (entry.page + 1).coerceAtMost(entry.totalPages),
        entry.totalPages,
    )
    else -> stringResource(R.string.history_in_progress)
}

@Composable
private fun lastReadLabel(then: Long): String {
    if (then <= 0L) return stringResource(R.string.history_not_read)
    val relative = DateUtils.getRelativeTimeSpanString(
        then,
        System.currentTimeMillis(),
        DateUtils.MINUTE_IN_MILLIS,
    ).toString()
    return stringResource(R.string.history_last_read, relative)
}
