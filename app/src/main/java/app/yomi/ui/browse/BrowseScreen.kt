package app.yomi.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yomi.Graph
import app.yomi.data.ShelfImporter
import app.yomi.design.YSpace
import app.yomi.design.YEmptyState
import app.yomi.design.YIconButton
import app.yomi.design.YRadius
import app.yomi.design.YTopBar
import app.yomi.source.SManga
import app.yomi.source.mangaId
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Everything the installed sources can offer, before anything is added to the
 * library. Right now that is the device shelf; a remote source plugs in here
 * without changing this screen, because it only ever asks a [Source] for titles.
 */
@Composable
fun BrowseScreen(onOpen: (Long) -> Unit) {
    val libraryIds by Graph.library.observeLibrary().collectAsState(initial = emptyList())
    val owned = remember(libraryIds) { libraryIds.map { it.id }.toSet() }
    val scope = rememberCoroutineScope()
    val importer = remember { ShelfImporter(Graph.local(), Graph.library) }

    var titles by remember { mutableStateOf<List<SManga>?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var opening by remember { mutableStateOf<String?>(null) }

    suspend fun load() {
        failure = null
        titles = runCatching { withContext(Dispatchers.IO) { Graph.local().popular() } }
            .getOrElse {
                failure = it.message ?: "The shelf could not be listed."
                emptyList()
            }
    }

    LaunchedEffect(Unit) { load() }

    LazyColumn(
        contentPadding = PaddingValues(bottom = YSpace.pageBottom),
        verticalArrangement = Arrangement.spacedBy(0.dp),
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        item {
            YTopBar(
                title = "Browse",
                subtitle = when {
                    titles == null -> "Reading the shelf…"
                    titles.orEmpty().isEmpty() -> "Nothing on the shelf"
                    else -> "${titles.orEmpty().size} titles on the shelf"
                },
                actions = {
                    YIconButton(
                        icon = Icons.Rounded.Refresh,
                        label = "Reload the shelf",
                        onClick = { scope.launch { load() } },
                    )
                },
            )
        }

        when {
            titles == null -> item {
                Box(modifier = Modifier.fillMaxWidth().padding(YSpace.xxl), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }

            failure != null -> item {
                YEmptyState(
                    title = "The shelf is unreadable",
                    body = failure.orEmpty(),
                    actionLabel = "Try again",
                    onAction = { scope.launch { load() } },
                )
            }

            titles.orEmpty().isEmpty() -> item {
                YEmptyState(
                    title = "No titles on the shelf",
                    body = "Add a folder per title here, then reload:\n${Graph.local().shelfPath()}",
                    actionLabel = "Reload",
                    onAction = { scope.launch { load() } },
                )
            }

            else -> items(titles.orEmpty(), key = { it.url }) { manga ->
                val busy = opening == manga.url
                ShelfRow(
                    manga = manga,
                    inLibrary = owned.contains(mangaId(Graph.local().id, manga.url)),
                    busy = busy,
                    onClick = {
                        if (!busy) {
                            scope.launch {
                                opening = manga.url
                                val result = runCatching { withContext(Dispatchers.IO) { importer.save(manga, inLibrary = false) } }
                                opening = null
                                result.getOrNull()?.let { (id, _) -> onOpen(id) }
                                    ?: run { failure = "Could not open \"${manga.title}\"." }
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun ShelfRow(
    manga: SManga,
    inLibrary: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !busy, onClick = onClick)
            .padding(horizontal = YSpace.gutter, vertical = YSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = manga.coverUrl,
            contentDescription = null,
            placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
            error = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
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
                text = when {
                    busy -> "Opening…"
                    inLibrary -> "In library"
                    else -> "On the shelf"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (inLibrary) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
