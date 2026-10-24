package app.yomi.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.yomi.Graph
import app.yomi.data.ShelfImporter
import app.yomi.design.YSpace
import app.yomi.design.YSize
import app.yomi.design.YEmptyState
import app.yomi.design.YIconButton
import app.yomi.design.YTopBar
import app.yomi.ui.common.MangaCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The shelf the user opens the app for: everything marked as in-library.
 *
 * The scan action sits in the top bar rather than behind a menu, because a new
 * user has an empty shelf and no way to know one exists — the empty state names
 * it and points at the same action.
 */
@Composable
fun LibraryScreen(onOpen: (Long) -> Unit) {
    val titles by Graph.library.observeLibrary().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val importer = remember { ShelfImporter(Graph.local(), Graph.library) }

    var busy by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<String?>(null) }

    val scan: () -> Unit = {
        if (!busy) {
            scope.launch {
                busy = true
                val result = withContext(Dispatchers.IO) { importer.importAll() }
                busy = false
                report = when {
                    result.titles == 0 && result.failures.isEmpty() ->
                        "The shelf is empty · ${Graph.local().shelfPath()}"

                    result.failures.isNotEmpty() ->
                        "${result.titles} titles · ${result.chapters} chapters · ${result.failures.size} failed"

                    else -> "${result.titles} titles · ${result.chapters} chapters"
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = YSize.coverWidth),
            contentPadding = PaddingValues(
                start = YSpace.gutter,
                end = YSpace.gutter,
                bottom = YSpace.pageBottom,
            ),
            horizontalArrangement = Arrangement.spacedBy(YSpace.md),
            verticalArrangement = Arrangement.spacedBy(YSpace.lg),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                YTopBar(
                    title = "Library",
                    subtitle = subtitleFor(titles.size, busy),
                    actions = {
                        YIconButton(
                            icon = Icons.Rounded.Refresh,
                            label = "Scan shelf",
                            onClick = scan,
                            enabled = !busy,
                        )
                    },
                )
            }

            if (titles.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    YEmptyState(
                        title = "Nothing on the shelf yet",
                        body = "One folder per title, images or .cbz inside, then scan. " +
                            "Nothing leaves this device.",
                        actionLabel = if (busy) "Scanning…" else "Scan the shelf",
                        onAction = scan,
                    )
                }
            } else {
                items(titles, key = { it.id }) { manga ->
                    MangaCard(
                        title = manga.title,
                        coverUrl = manga.coverUrl,
                        supporting = manga.author,
                        onClick = { onOpen(manga.id) },
                    )
                }
            }

            if (report != null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = report.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = YSpace.xs),
                    )
                }
            }
        }
    }
}

private fun subtitleFor(count: Int, busy: Boolean): String = when {
    busy -> "Scanning the shelf…"
    count == 0 -> "No titles"
    count == 1 -> "1 title"
    else -> "$count titles"
}
