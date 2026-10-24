package app.yomi.ui.library

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yomi.Graph
import app.yomi.data.ContinueEntry
import app.yomi.data.ImportReport
import app.yomi.data.LibrarySort
import app.yomi.data.ShelfImporter
import app.yomi.data.searchLibrary
import app.yomi.data.sortLibrary
import app.yomi.design.YActionButton
import app.yomi.design.YActionStyle
import app.yomi.design.YBadge
import app.yomi.design.YCover
import app.yomi.design.YEmptyState
import app.yomi.design.YIconButton
import app.yomi.design.YMark
import app.yomi.design.YRadius
import app.yomi.design.YSpace
import app.yomi.design.YSize
import app.yomi.design.YTopBar
import app.yomi.ui.common.MangaCard
import app.yomi.ui.common.openGuide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The shelf the user opens the app for: continuing, then everything else.
 *
 * "Continue reading" comes before the grid because a returning reader has one
 * intention — resume — and a wall of covers makes them re-find a chapter they
 * already chose. The empty state is a real onboarding path, not a sentence that
 * points at an unlabeled icon.
 */
@Composable
fun LibraryScreen(
    onOpen: (Long) -> Unit,
    onResume: (Long, String) -> Unit,
    onOpenGuide: (Long, String) -> Unit,
    onChooseWelcome: () -> Unit,
) {
    val titles by Graph.library.observeLibrary().collectAsState(initial = emptyList())
    val continueReading by Graph.library.observeContinue(6).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val importer = remember { ShelfImporter(Graph.local(), Graph.library) }

    var busy by remember { mutableStateOf(false) }
    var guideBusy by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<ImportReport?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf(LibrarySort.Title) }
    var sortMenu by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

    val visible = remember(titles, sort, query) {
        searchLibrary(sortLibrary(titles, sort), query)
    }

    fun scan() {
        if (busy) return
        scope.launch {
            busy = true
            message = null
            val result = withContext(Dispatchers.IO) { runCatching { importer.importAll() } }
            busy = false
            result.onSuccess { report = it }
                .onFailure { message = it.message ?: "The shelf could not be scanned." }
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
                message = "That folder cannot be kept across restarts; choose another."
            }
        }
    }

    fun startGuide() {
        if (guideBusy) return
        scope.launch {
            guideBusy = true
            message = null
            val result = runCatching { openGuide() }
            guideBusy = false
            result.onSuccess { onOpenGuide(it.mangaId, it.chapterUrl) }
                .onFailure { message = it.message ?: "The guide could not be opened." }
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
                    horizontalPadding = 0.dp,
                    actions = {
                        YIconButton(
                            icon = if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                            label = if (searchOpen) "Close search" else "Search library",
                            onClick = {
                                searchOpen = !searchOpen
                                if (!searchOpen) query = ""
                            },
                        )
                        Box {
                            YIconButton(
                                icon = Icons.AutoMirrored.Rounded.Sort,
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
                        Box {
                            YIconButton(
                                icon = Icons.Rounded.MoreVert,
                                label = "Library actions",
                                onClick = { menuOpen = true },
                            )
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Choose shelf folder") },
                                    leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
                                    enabled = !busy,
                                    onClick = {
                                        menuOpen = false
                                        chooseFolder.launch(null)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (busy) "Scanning…" else "Scan the shelf") },
                                    leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                                    enabled = !busy,
                                    onClick = {
                                        menuOpen = false
                                        scan()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Show welcome screen") },
                                    leadingIcon = { Icon(Icons.Rounded.AutoStories, null) },
                                    enabled = !busy,
                                    onClick = {
                                        menuOpen = false
                                        onChooseWelcome()
                                    },
                                )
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
                            .padding(vertical = YSpace.sm),
                    )
                }
            }

            if (titles.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyShelf(
                        busy = busy,
                        guideBusy = guideBusy,
                        report = report,
                        message = message,
                        onChooseFolder = { chooseFolder.launch(null) },
                        onStartGuide = { startGuide() },
                        onShowWelcome = onChooseWelcome,
                    )
                }
            } else {
                if (continueReading.isNotEmpty() && query.isBlank()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column {
                            SectionLabel(
                                title = "Continue reading",
                                supporting = "Pick up exactly where you stopped",
                            )
                            LazyRow(
                                contentPadding = PaddingValues(end = YSpace.gutter),
                                horizontalArrangement = Arrangement.spacedBy(YSpace.sm),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                rowItems(continueReading, key = { it.manga.id }) { entry ->
                                    ContinueCard(
                                        entry = entry,
                                        onClick = {
                                            if (entry.chapterRead) {
                                                onOpen(entry.manga.id)
                                            } else {
                                                onResume(entry.manga.id, entry.chapterUrl)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                item(span = { GridItemSpan(maxLineSpan) }) {
                    SectionLabel(
                        title = if (query.isBlank()) "Your shelf" else "Search results",
                        supporting = when {
                            query.isNotBlank() -> if (visible.size == 1) {
                                "1 matching title"
                            } else {
                                "${visible.size} matching titles"
                            }
                            titles.size == 1 -> "1 title"
                            else -> "${titles.size} titles"
                        },
                    )
                }

                if (report != null || message != null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = message ?: reportLabel(report!!),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (message != null) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = YSpace.sm),
                        )
                    }
                }

                if (visible.isEmpty()) {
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
            }
        }
    }
}

@Composable
private fun EmptyShelf(
    busy: Boolean,
    guideBusy: Boolean,
    report: ImportReport?,
    message: String?,
    onChooseFolder: () -> Unit,
    onStartGuide: () -> Unit,
    onShowWelcome: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = YSpace.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(YRadius.sheet))
                .background(scheme.surfaceVariant)
                .border(1.dp, scheme.outlineVariant, RoundedCornerShape(YRadius.sheet))
                .padding(YSpace.xl),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                YMark(modifier = Modifier.size(72.dp))
                Spacer(Modifier.height(YSpace.lg))
                Text(
                    text = "An empty shelf is a starting point.",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(YSpace.xs))
                Text(
                    text = "Choose the folder that holds your manga — one folder per title, " +
                        "images or .cbz inside — or read the guide that is already here. " +
                        "Nothing leaves this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(YSpace.lg))
                YActionButton(
                    label = if (busy) "Scanning…" else "Choose my manga folder",
                    onClick = onChooseFolder,
                    icon = Icons.Rounded.FolderOpen,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy && !guideBusy,
                    loading = busy,
                )
                Spacer(Modifier.height(YSpace.sm))
                YActionButton(
                    label = "Open the built-in guide",
                    onClick = onStartGuide,
                    icon = Icons.Rounded.AutoStories,
                    style = YActionStyle.Tonal,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy && !guideBusy,
                    loading = guideBusy,
                )
                Spacer(Modifier.height(YSpace.sm))
                YActionButton(
                    label = "Show the welcome screen",
                    onClick = onShowWelcome,
                    style = YActionStyle.Quiet,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy && !guideBusy,
                )
                if (report != null) {
                    Spacer(Modifier.height(YSpace.md))
                    Text(
                        text = reportLabel(report),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (message != null) {
                    Spacer(Modifier.height(YSpace.sm))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(title: String, supporting: String? = null) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = YSpace.xs, bottom = YSpace.sm),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        if (supporting != null) {
            Text(
                text = supporting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ContinueCard(entry: ContinueEntry, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val page = entry.page.coerceAtLeast(0)
    val total = entry.totalPages.coerceAtLeast(0)
    val fraction = if (total > 0) {
        ((page + 1).toFloat() / total).coerceIn(0f, 1f)
    } else {
        0f
    }

    Row(
        modifier = Modifier
            .width(286.dp)
            .clip(RoundedCornerShape(YRadius.card))
            .background(scheme.surfaceVariant)
            .border(1.dp, scheme.outlineVariant, RoundedCornerShape(YRadius.card))
            .clickable(onClick = onClick)
            .padding(YSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        YCover(
            url = entry.manga.coverUrl,
            contentDescription = entry.manga.title,
            modifier = Modifier.width(64.dp),
            height = 88.dp,
        )
        Spacer(Modifier.width(YSpace.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.manga.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = entry.chapterName,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(YSpace.xs))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (entry.chapterRead) Icons.Rounded.Check else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(YSpace.xs))
                Text(
                    text = when {
                        entry.chapterRead -> "Finished · read again"
                        total > 0 -> "Page ${(page + 1).coerceAtMost(total)} of $total"
                        else -> "Continue"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.primary,
                    maxLines = 1,
                )
            }
            if (!entry.chapterRead && total > 0) {
                Spacer(Modifier.height(YSpace.xs))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(YRadius.pill))
                        .background(scheme.outlineVariant),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(3.dp)
                            .background(scheme.primary),
                    )
                }
            }
        }
    }
}

private fun subtitleFor(count: Int, visible: Int, query: String, busy: Boolean): String = when {
    busy -> "Scanning the shelf…"
    count == 0 -> "No titles yet"
    query.isNotBlank() -> "$visible of $count titles"
    count == 1 -> "1 title"
    else -> "$count titles"
}

private fun reportLabel(report: ImportReport): String {
    if (report.titles == 0 && report.failures.isEmpty()) return "No titles found in that folder."
    val titles = if (report.titles == 1) "1 title" else "${report.titles} titles"
    val chapters = if (report.chapters == 1) "1 chapter" else "${report.chapters} chapters"
    val base = "$titles · $chapters"
    return if (report.failures.isEmpty()) base else "$base · ${report.failures.size} failed"
}
