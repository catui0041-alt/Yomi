package app.yomi.ui.downloads

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yomi.Graph
import app.yomi.R
import app.yomi.data.StorageTools
import app.yomi.design.YEmptyState
import app.yomi.design.YIconButton
import app.yomi.design.YProgressBar
import app.yomi.design.YSectionHeader
import app.yomi.design.YSpace
import app.yomi.design.YTopBar
import app.yomi.download.NO_SPACE_REASON
import app.yomi.download.downloadKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One downloaded chapter as this screen shows it. */
private data class StoredRow(
    val chapterUrl: String,
    val name: String,
    val bytes: Long,
    val pages: Int,
)

private data class StoredTitle(
    val mangaId: Long,
    val title: String,
    val chapters: List<StoredRow>,
) {
    val bytes: Long get() = chapters.sumOf { it.bytes }
}

/**
 * Everything on the device: what is arriving, what failed, and what is already
 * here with its size.
 *
 * Sizes are read from the files, not from a database row, so they cannot drift
 * away from the disk after a manual delete or a failed write.
 */
@Composable
fun DownloadsScreen(onBack: () -> Unit) {
    val queue by Graph.downloaderQueue.state.collectAsState()
    val scope = rememberCoroutineScope()
    var stored by remember { mutableStateOf<List<StoredTitle>>(emptyList()) }
    var freeBytes by remember { mutableStateOf(0L) }
    var reload by remember { mutableStateOf(0) }
    var removing by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(reload, queue.isIdle) {
        val loaded = withContext(Dispatchers.IO) { loadStored() }
        stored = loaded
        freeBytes = Graph.downloads.freeBytes()
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = YSpace.xxl),
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .testTag("downloads"),
    ) {
        item {
            YTopBar(
                title = stringResource(R.string.downloads_title),
                subtitle = stringResource(
                    R.string.downloads_subtitle,
                    StorageTools.formatBytes(stored.sumOf { it.bytes }),
                    StorageTools.formatBytes(freeBytes),
                ),
                leading = {
                    YIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        label = stringResource(R.string.downloads_back),
                        onClick = onBack,
                    )
                },
            )
        }

        if (queue.active.isNotEmpty()) {
            item {
                YSectionHeader(title = stringResource(R.string.downloads_active))
            }
            items(queue.active.entries.toList(), key = { it.key }) { (key, entry) ->
                ActiveRow(
                    title = entry.chapterName,
                    subtitle = entry.mangaTitle,
                    progress = queue.progress[key] ?: (0 to 0),
                    onPause = {
                        Graph.downloaderQueue.pause(entry.mangaId, entry.chapterUrl)
                    },
                    onCancel = {
                        Graph.downloaderQueue.cancel(entry.mangaId, entry.chapterUrl)
                    },
                )
            }
        }

        if (queue.pending.isNotEmpty()) {
            item {
                YSectionHeader(
                    title = stringResource(R.string.downloads_waiting),
                    supporting = stringResource(R.string.downloads_waiting_count, queue.pending.size),
                )
            }
            items(queue.pending, key = { downloadKey(it.mangaId, it.chapterUrl) }) { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = YSpace.gutter, vertical = YSpace.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.chapterName,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = entry.mangaTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    YIconButton(
                        icon = Icons.Rounded.Pause,
                        label = stringResource(R.string.downloads_pause),
                        onClick = {
                            Graph.downloaderQueue.pause(entry.mangaId, entry.chapterUrl)
                        },
                    )
                    YIconButton(
                        icon = Icons.Rounded.Close,
                        label = stringResource(R.string.downloads_cancel),
                        onClick = {
                            Graph.downloaderQueue.cancel(entry.mangaId, entry.chapterUrl)
                        },
                    )
                }
            }
        }

        if (queue.paused.isNotEmpty()) {
            item {
                YSectionHeader(
                    title = stringResource(R.string.downloads_paused),
                    supporting = stringResource(R.string.downloads_paused_supporting),
                )
            }
            items(queue.paused, key = { downloadKey(it.mangaId, it.chapterUrl) }) { entry ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = YSpace.gutter, vertical = YSpace.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.chapterName,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = entry.mangaTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    YIconButton(
                        icon = Icons.Rounded.PlayArrow,
                        label = stringResource(R.string.downloads_resume),
                        onClick = {
                            Graph.downloaderQueue.resume(entry.mangaId, entry.chapterUrl)
                        },
                    )
                    YIconButton(
                        icon = Icons.Rounded.Close,
                        label = stringResource(R.string.downloads_cancel),
                        onClick = {
                            Graph.downloaderQueue.cancel(entry.mangaId, entry.chapterUrl)
                        },
                    )
                }
            }
        }

        if (queue.failures.isNotEmpty()) {
            item {
                YSectionHeader(
                    title = stringResource(R.string.downloads_failed),
                    supporting = stringResource(R.string.downloads_failed_supporting),
                )
            }
            items(queue.failures.entries.toList(), key = { it.key }) { (key, reason) ->
                val entry = queue.failedEntries[key]
                val mangaId = entry?.mangaId ?: key.substringBefore('\u0000').toLongOrNull()
                val chapterUrl = entry?.chapterUrl ?: key.substringAfter('\u0000')
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = YSpace.gutter, vertical = YSpace.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry?.chapterName ?: chapterUrl,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (reason == NO_SPACE_REASON) {
                                stringResource(R.string.manga_download_no_space)
                            } else {
                                reason
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (mangaId != null) {
                        YIconButton(
                            icon = Icons.Rounded.Refresh,
                            label = stringResource(R.string.downloads_retry),
                            onClick = { Graph.downloaderQueue.retry(mangaId, chapterUrl) },
                        )
                    }
                }
            }
            item {
                Text(
                    text = stringResource(R.string.downloads_clear_failures),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { Graph.downloaderQueue.clearFailures() }
                        .padding(horizontal = YSpace.gutter, vertical = YSpace.sm),
                )
            }
        }

        if (stored.isEmpty() && queue.isIdle) {
            item {
                YEmptyState(
                    title = stringResource(R.string.downloads_empty_title),
                    body = stringResource(R.string.downloads_empty_body),
                )
            }
        }

        stored.forEach { title ->
            item(key = "title-${title.mangaId}") {
                YSectionHeader(
                    title = title.title,
                    supporting = StorageTools.formatBytes(title.bytes),
                )
            }
            items(title.chapters, key = { "${title.mangaId}-${it.chapterUrl}" }) { chapter ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = YSpace.gutter, vertical = YSpace.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DownloadDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(YSpace.md))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = chapter.name,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(
                                R.string.downloads_chapter_detail,
                                chapter.pages,
                                StorageTools.formatBytes(chapter.bytes),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    YIconButton(
                        icon = Icons.Rounded.DeleteOutline,
                        label = stringResource(R.string.downloads_remove),
                        enabled = removing == null,
                        onClick = {
                            removing = chapter.chapterUrl
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    Graph.downloads.remove(title.mangaId, chapter.chapterUrl)
                                }
                                removing = null
                                reload++
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveRow(
    title: String,
    subtitle: String,
    progress: Pair<Int, Int>,
    onPause: () -> Unit,
    onCancel: () -> Unit,
) {
    val total = progress.second.coerceAtLeast(0)
    val stored = progress.first.coerceAtLeast(0)
    val fraction = if (total > 0) stored.toFloat() / total else 0f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = YSpace.gutter, vertical = YSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(YSpace.xs))
            YProgressBar(fraction = fraction)
            Spacer(Modifier.height(YSpace.xs))
            Text(
                text = if (total > 0) {
                    stringResource(R.string.downloads_progress, stored, total)
                } else {
                    stringResource(R.string.downloads_starting)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(YSpace.sm))
        YIconButton(
            icon = Icons.Rounded.Pause,
            label = stringResource(R.string.downloads_pause),
            onClick = onPause,
        )
        YIconButton(
            icon = Icons.Rounded.Close,
            label = stringResource(R.string.downloads_cancel),
            onClick = onCancel,
        )
    }
}

/**
 * Reads the disk and joins it with the library.
 *
 * A chapter whose row no longer exists keeps its download and shows its URL:
 * deleting a title is not an instruction to delete files the reader paid data
 * for, and the screen must still be able to show and remove them.
 */
private suspend fun loadStored(): List<StoredTitle> {
    val storage = Graph.downloads
    return storage.downloadedMangaIds().mapNotNull { mangaId ->
        val manga = Graph.library.manga(mangaId) ?: return@mapNotNull null
        val names = Graph.library.chapters(mangaId).associate { it.url to it.name }
        val rows = storage.downloadedChapters(mangaId)
            .map { row ->
                StoredRow(
                    chapterUrl = row.chapterUrl,
                    name = names[row.chapterUrl] ?: row.chapterUrl,
                    bytes = row.bytes,
                    pages = row.pages,
                )
            }
            .sortedBy { it.name }
        StoredTitle(mangaId = mangaId, title = manga.title, chapters = rows)
    }.sortedBy { it.title.lowercase() }
}
