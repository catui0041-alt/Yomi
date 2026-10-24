package app.yomi.ui.library

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.yomi.Graph
import app.yomi.data.LibrarySort
import app.yomi.data.ShelfImporter
import app.yomi.data.searchLibrary
import app.yomi.data.sortLibrary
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
    val context = LocalContext.current
    val importer = remember { ShelfImporter(Graph.local(), Graph.library) }

    var busy by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf(LibrarySort.Title) }
    var sortMenu by remember { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    val visible = remember(titles, sort, query) {
        searchLibrary(sortLibrary(titles, sort), query)
    }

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

    val chooseFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            val kept = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }.isSuccess

            if (kept) {
                Graph.shelfLocation.useTree(uri)
                scan()
            } else {
                report = "That folder cannot be kept across restarts; choose another."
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
                    subtitle = subtitleFor(titles.size, visible.size, query, busy),
                    actions = {
                        YIconButton(
                            icon = if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                            label = if (searchOpen) "Close search" else "Search library",
                            onClick = {
                                searchOpen = !searchOpen
                                if (!searchOpen) query = ""
                            },
                        )
                        YIconButton(
                            icon = Icons.Rounded.FolderOpen,
                            label = "Choose shelf folder",
                            onClick = { chooseFolder.launch(null) },
                        )
                        YIconButton(
                            icon = Icons.Rounded.Refresh,
                            label = "Scan shelf",
                            onClick = scan,
                            enabled = !busy,
                        )
                        Box {
                            YIconButton(
                                icon = Icons.Rounded.Sort,
                                label = "Sort library",
                                onClick = { sortMenu = true },
                            )
                            DropdownMenu(
                                expanded = sortMenu,
                                onDismissRequest = { sortMenu = false },
                            ) {
                                LibrarySort.entries.forEach { option ->
                                    DropdownMenuItem(
                                        text = { Text(option.label) },
                                        onClick = {
                                            sort = option
                                            sortMenu = false
                                        },
                                        trailingIcon = {
                                            if (option == sort) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = "Selected",
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    },
                )
            }

            if (searchOpen) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = { Text("Search title or author") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                            )
                        },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = YSpace.gutter, vertical = YSpace.sm),
                    )
                }
            }

            if (titles.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    YEmptyState(
                        title = "Nothing on the shelf yet",
                        body = "Pick the folder that holds your manga — one folder per title, " +
                            "images or .cbz inside — or put files in the app shelf and scan. " +
                            "Nothing leaves this device.",
                        actionLabel = if (busy) "Scanning…" else "Scan the shelf",
                        onAction = scan,
                    )
                }
            } else if (visible.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    YEmptyState(
                        title = "No matches",
                        body = "No title or author matches \"${query.trim()}\".",
                        actionLabel = "Clear search",
                        onAction = { query = "" },
                    )
                }
            } else {
                items(visible, key = { it.id }) { manga ->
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

private fun subtitleFor(count: Int, visible: Int, query: String, busy: Boolean): String = when {
    busy -> "Scanning the shelf…"
    count == 0 -> "No titles"
    query.isNotBlank() -> "$visible of $count titles"
    count == 1 -> "1 title"
    else -> "$count titles"
}
