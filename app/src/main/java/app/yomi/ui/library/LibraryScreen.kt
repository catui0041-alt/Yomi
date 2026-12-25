package app.yomi.ui.library

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yomi.Graph
import app.yomi.R
import app.yomi.data.BackupCodec
import app.yomi.data.BackupPreview
import app.yomi.data.BackupSnapshot
import app.yomi.data.BackupStore
import app.yomi.data.CategoryEntity
import app.yomi.data.ContinueEntry
import app.yomi.data.MangaCategoryEntity
import app.yomi.data.ImportReport
import app.yomi.data.LibraryEntry
import app.yomi.data.LibraryFilter
import app.yomi.data.LibrarySort
import app.yomi.data.ShelfImporter
import app.yomi.data.filterLibraryEntries
import app.yomi.data.filterLibraryEntriesBySource
import app.yomi.data.hasNewChapters
import app.yomi.data.searchLibraryEntries
import app.yomi.data.sortLibraryEntries
import app.yomi.design.YActionButton
import app.yomi.design.YActionStyle
import app.yomi.design.YCover
import app.yomi.design.YEmptyState
import app.yomi.design.YIconButton
import app.yomi.design.YMark
import app.yomi.design.YProgressBar
import app.yomi.design.YRadius
import app.yomi.design.YSectionHeader
import app.yomi.design.YSpace
import app.yomi.design.YSize
import app.yomi.design.YTopBar
import app.yomi.ui.common.MangaCard
import app.yomi.ui.common.MangaRow
import app.yomi.ui.common.openGuide
import app.yomi.ui.common.sourceLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The shelf the user opens the app for: continuing, then everything else.
 *
 * "Continue reading" comes before the shelf because a returning reader has one
 * intention — resume — and a wall of covers makes them re-find a chapter they
 * already chose. The empty state is a real onboarding path, not a sentence that
 * points at an unlabeled icon. It offers the local folder, a backup restore, the
 * optional guide and the sources tab without pretending a remote source exists.
 */
@Composable
fun LibraryScreen(
    onOpen: (Long) -> Unit,
    onResume: (Long, String) -> Unit,
    onOpenGuide: (Long, String) -> Unit,
    onBrowse: () -> Unit,
    onSearchSources: (String) -> Unit,
) {
    val entryFlow by Graph.library.observeLibraryEntries().collectAsState(initial = null)
    val entries = entryFlow.orEmpty()
    // A plain map, not a Flow per card: the shelf re-reads one value per title,
    // and the badge is decoration, so it must never delay the covers.
    val seenChapters by Graph.chapterNews.seen.collectAsState()
    val extensionRevision by Graph.extensionRevision.collectAsState()
    val sources = remember(extensionRevision) { Graph.sources().all() }
    val continueReading by Graph.library.observeContinue(6).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val importer = remember { ShelfImporter(Graph.local(), Graph.library) }

    var busy by remember { mutableStateOf(false) }
    var guideBusy by remember { mutableStateOf(false) }
    var backupBusy by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<ImportReport?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var backupStatus by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var checkStatus by remember { mutableStateOf<String?>(null) }
    var layout by rememberSaveable { mutableStateOf(LibraryLayout.Grid) }
    var sort by rememberSaveable { mutableStateOf(LibrarySort.Title) }
    var sortMenu by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var filterIndex by rememberSaveable { mutableStateOf(LibraryFilter.All.ordinal) }
    val filter = LibraryFilter.entries[filterIndex.coerceIn(0, LibraryFilter.entries.lastIndex)]
    var sourceFilter by rememberSaveable { mutableStateOf<String?>(null) }
    val categories by Graph.library.observeCategories().collectAsState(initial = emptyList())
    val assignments by Graph.library.observeAssignments().collectAsState(initial = emptyList())
    var categoryFilter by rememberSaveable { mutableStateOf<Long?>(null) }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var selection by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var manageCategories by remember { mutableStateOf(false) }
    var assignCategories by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<Pair<BackupSnapshot, BackupPreview>?>(null) }

    val selectionMode = selection.isNotEmpty()
    val toggleSelection: (Long) -> Unit = { id ->
        selection = if (id in selection) selection - id else selection + id
    }
    BackHandler(enabled = selectionMode) { selection = emptySet() }

    val sourceOptions = remember(entries, sources) {
        entries.map { it.manga.sourceId }.distinct()
            .map { id -> id to (sources.firstOrNull { it.id == id }?.name ?: id) }
            .sortedBy { it.second.lowercase() }
    }
    val sourceIds = remember(sourceOptions) { sourceOptions.map { it.first }.toSet() }
    // A removed extension must not leave the shelf filtered to nothing.
    val activeSource = sourceFilter?.takeIf { it in sourceIds }

    val visibleCategories = remember(categories, showHidden) {
        categories.filter { showHidden || !it.hidden }
    }
    val hiddenCategoryIds = remember(categories) {
        categories.filter { it.hidden }.mapTo(HashSet()) { it.id }
    }
    val hiddenMangaIds = remember(assignments, hiddenCategoryIds) {
        if (hiddenCategoryIds.isEmpty()) {
            emptySet()
        } else {
            assignments.filter { it.categoryId in hiddenCategoryIds }
                .mapTo(HashSet()) { it.mangaId }
        }
    }
    val assignedByManga = remember(assignments) {
        assignments.groupBy({ it.mangaId }, { it.categoryId })
    }
    val activeCategory = categoryFilter?.takeIf { id -> visibleCategories.any { it.id == id } }

    val visible = remember(
        entries,
        sort,
        query,
        filter,
        activeSource,
        activeCategory,
        showHidden,
        hiddenMangaIds,
        assignedByManga,
    ) {
        val base = entries.filter { entry ->
            (showHidden || entry.manga.id !in hiddenMangaIds) &&
                (activeCategory == null || activeCategory in assignedByManga[entry.manga.id].orEmpty())
        }
        searchLibraryEntries(
            filterLibraryEntriesBySource(
                filterLibraryEntries(sortLibraryEntries(base, sort), filter),
                activeSource,
            ),
            query,
        )
    }

    fun scan() {
        if (busy) return
        scope.launch {
            busy = true
            message = null
            val result = withContext(Dispatchers.IO) { runCatching { importer.importAll() } }
            busy = false
            result.onSuccess { report = it }
                .onFailure {
                    message = context.getString(
                        R.string.library_scan_failed,
                        it.message ?: context.getString(R.string.error_unknown),
                    )
                }
        }
    }

    // Every title is asked once, in order, and a source that throws does not
    // stop the rest. The summary says how many were checked and how many failed,
    // so a half-done check never reads as a clean one.
    fun checkAll() {
        if (checking || entries.isEmpty()) return
        scope.launch {
            checking = true
            checkStatus = null
            val total = entries.size
            var done = 0
            var arrived = 0
            var failed = 0
            for (entry in entries) {
                val title = entry.manga
                checkStatus = context.getString(R.string.library_check_running, done + 1, total)
                try {
                    arrived += withContext(Dispatchers.IO) { Graph.updater.check(title) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    failed++
                }
                done++
            }

            val titlesText = context.resources.getQuantityString(R.plurals.title_count, done, done)
            val newText = if (arrived == 0) {
                context.getString(R.string.manga_refresh_none)
            } else {
                context.resources.getQuantityString(R.plurals.manga_refresh_new, arrived, arrived)
            }
            checkStatus = if (failed == 0) {
                context.getString(R.string.library_check_done, titlesText, newText)
            } else {
                val failedText = context.resources.getQuantityString(
                    R.plurals.failure_count,
                    failed,
                    failed,
                )
                context.getString(R.string.library_check_done_failed, titlesText, newText, failedText)
            }
            checking = false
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
                message = context.getString(R.string.library_folder_failed)
            }
        }
    }

    val importBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            backupBusy = true
            backupStatus = null
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = BackupStore(context.contentResolver).read(uri)
                        val backup = BackupCodec.decode(text)
                        val preview = Graph.library.previewRestore(backup)
                        backup to preview
                    }
                }
                backupBusy = false
                result.onSuccess { pendingRestore = it }
                    .onFailure {
                        backupStatus = context.getString(
                            R.string.library_restore_failed,
                            it.message ?: context.getString(R.string.error_unknown),
                        )
                    }
            }
        }
    }

    fun confirmRestore() {
        val pending = pendingRestore ?: return
        pendingRestore = null
        backupBusy = true
        backupStatus = null
        scope.launch {
            val status = withContext(Dispatchers.IO) {
                runCatching {
                    val restored = Graph.library.restore(pending.first)
                    val titles = context.getString(
                        R.string.library_restore_title_detail,
                        restored.restored,
                        restored.added,
                        restored.updated,
                    )
                    val chapters = context.resources.getQuantityString(
                        R.plurals.chapter_count,
                        restored.chapters,
                        restored.chapters,
                    )
                    context.getString(R.string.library_restore_saved, titles, chapters)
                }.getOrElse {
                    context.getString(
                        R.string.library_restore_failed,
                        it.message ?: context.getString(R.string.error_unknown),
                    )
                }
            }
            backupBusy = false
            backupStatus = status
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
                .onFailure {
                    message = context.getString(
                        R.string.library_guide_failed,
                        it.message ?: context.getString(R.string.error_unknown),
                    )
                }
        }
    }

    LazyVerticalGrid(
        columns = if (layout == LibraryLayout.Grid) {
            GridCells.Adaptive(minSize = YSize.coverWidth)
        } else {
            GridCells.Fixed(1)
        },
        contentPadding = PaddingValues(
            start = YSpace.gutter,
            end = YSpace.gutter,
            bottom = YSpace.pageBottom,
        ),
        horizontalArrangement = Arrangement.spacedBy(
            if (layout == LibraryLayout.Grid) YSpace.md else 0.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(YSpace.lg),
        modifier = Modifier
            .fillMaxSize()
            .testTag("library")
            .statusBarsPadding(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            YTopBar(
                title = if (selectionMode) {
                    stringResource(R.string.library_selected_count, selection.size)
                } else {
                    stringResource(R.string.library_title)
                },
                subtitle = if (selectionMode) {
                    null
                } else {
                    librarySubtitle(
                        count = entries.size,
                        visible = visible.size,
                        query = query,
                        filtered = filter != LibraryFilter.All ||
                            activeSource != null ||
                            activeCategory != null,
                        busy = busy,
                        loading = entryFlow == null,
                    )
                },
                leading = if (selectionMode) {
                    {
                        YIconButton(
                            icon = Icons.Rounded.Close,
                            label = stringResource(R.string.library_clear_selection),
                            onClick = { selection = emptySet() },
                        )
                    }
                } else {
                    null
                },
                horizontalPadding = 0.dp,
                actions = {
                    if (selectionMode) {
                        YIconButton(
                            icon = Icons.Rounded.FavoriteBorder,
                            label = stringResource(R.string.library_selection_favorite),
                            onClick = {
                                val ids = selection.toList()
                                selection = emptySet()
                                scope.launch { ids.forEach { Graph.library.setFavorite(it, true) } }
                            },
                        )
                        YIconButton(
                            icon = Icons.Rounded.FolderOpen,
                            label = stringResource(R.string.library_selection_categories),
                            onClick = { assignCategories = true },
                        )
                        YIconButton(
                            icon = Icons.Rounded.RemoveCircleOutline,
                            label = stringResource(R.string.library_selection_remove),
                            onClick = {
                                val ids = selection.toList()
                                selection = emptySet()
                                scope.launch { ids.forEach { Graph.library.setInLibrary(it, false) } }
                            },
                        )
                    } else {
                    YIconButton(
                        icon = if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                        label = stringResource(
                            if (searchOpen) R.string.library_search_close else R.string.library_search_open,
                        ),
                        onClick = {
                            searchOpen = !searchOpen
                            if (!searchOpen) query = ""
                        },
                    )
                    YIconButton(
                        icon = if (layout == LibraryLayout.Grid) {
                            Icons.AutoMirrored.Rounded.ViewList
                        } else {
                            Icons.Rounded.GridView
                        },
                        label = stringResource(
                            if (layout == LibraryLayout.Grid) {
                                R.string.library_switch_to_list
                            } else {
                                R.string.library_switch_to_grid
                            },
                        ),
                        onClick = {
                            layout = if (layout == LibraryLayout.Grid) {
                                LibraryLayout.List
                            } else {
                                LibraryLayout.Grid
                            }
                        },
                    )
                    Box {
                        YIconButton(
                            icon = Icons.AutoMirrored.Rounded.Sort,
                            label = stringResource(R.string.library_sort),
                            onClick = { sortMenu = true },
                        )
                        DropdownMenu(
                            expanded = sortMenu,
                            onDismissRequest = { sortMenu = false },
                        ) {
                            LibrarySort.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label()) },
                                    onClick = {
                                        sort = option
                                        sortMenu = false
                                    },
                                    trailingIcon = {
                                        if (option == sort) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = stringResource(R.string.action_selected),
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
                            label = stringResource(R.string.library_actions),
                            onClick = { menuOpen = true },
                        )
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.library_check_all)) },
                                leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                                enabled = !checking && entries.isNotEmpty(),
                                onClick = {
                                    menuOpen = false
                                    checkAll()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.library_manage_categories)) },
                                leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
                                enabled = entries.isNotEmpty(),
                                onClick = {
                                    menuOpen = false
                                    manageCategories = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.library_choose_folder)) },
                                leadingIcon = { Icon(Icons.Rounded.FolderOpen, null) },
                                enabled = !busy,
                                onClick = {
                                    menuOpen = false
                                    chooseFolder.launch(null)
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            if (busy) R.string.library_scanning else R.string.library_scan,
                                        ),
                                    )
                                },
                                leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                                enabled = !busy,
                                onClick = {
                                    menuOpen = false
                                    scan()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.library_restore_backup)) },
                                leadingIcon = { Icon(Icons.Rounded.Restore, null) },
                                enabled = !backupBusy,
                                onClick = {
                                    menuOpen = false
                                    importBackup.launch(
                                        arrayOf(
                                            "application/json",
                                            "text/plain",
                                            "application/octet-stream",
                                        ),
                                    )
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
                    placeholder = { Text(stringResource(R.string.library_search_hint)) },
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

        if (entries.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(YSpace.sm),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = YSpace.sm),
                ) {
                    rowItems(LibraryFilter.entries, key = { it.name }) { option ->
                        FilterChip(
                            selected = filter == option,
                            onClick = { filterIndex = option.ordinal },
                            label = { Text(option.label()) },
                            modifier = Modifier.testTag(
                                "library-filter-${option.name.lowercase()}",
                            ),
                        )
                    }
                }
            }

            if (sourceOptions.size > 1) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(YSpace.sm),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = YSpace.sm),
                    ) {
                        item(key = "all-sources") {
                            FilterChip(
                                selected = activeSource == null,
                                onClick = { sourceFilter = null },
                                label = { Text(stringResource(R.string.library_source_all)) },
                                modifier = Modifier.testTag("library-source-all"),
                            )
                        }
                        rowItems(sourceOptions, key = { it.first }) { (id, fallback) ->
                            FilterChip(
                                selected = activeSource == id,
                                onClick = { sourceFilter = id },
                                label = {
                                    Text(
                                        text = sourceLabel(id, fallback),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier.testTag("library-source-$id"),
                            )
                        }
                    }
                }
            }

            if (categories.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(YSpace.sm),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = YSpace.sm),
                    ) {
                        item(key = "all-categories") {
                            FilterChip(
                                selected = activeCategory == null,
                                onClick = { categoryFilter = null },
                                label = { Text(stringResource(R.string.library_category_all)) },
                                modifier = Modifier.testTag("library-category-all"),
                            )
                        }
                        rowItems(visibleCategories, key = { "category-${it.id}" }) { category ->
                            FilterChip(
                                selected = activeCategory == category.id,
                                onClick = { categoryFilter = category.id },
                                label = {
                                    Text(
                                        text = if (category.hidden) {
                                            stringResource(
                                                R.string.library_category_hidden_name,
                                                category.name,
                                            )
                                        } else {
                                            category.name
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier.testTag("library-category-${category.id}"),
                            )
                        }
                        if (categories.any { it.hidden }) {
                            item(key = "toggle-hidden") {
                                FilterChip(
                                    selected = showHidden,
                                    onClick = {
                                        showHidden = !showHidden
                                        if (!showHidden) {
                                            val filtered = categoryFilter
                                            if (
                                                filtered != null &&
                                                categories.any { it.id == filtered && it.hidden }
                                            ) {
                                                categoryFilter = null
                                            }
                                        }
                                    },
                                    label = {
                                        Text(
                                            stringResource(
                                                if (showHidden) {
                                                    R.string.library_categories_hide_hidden
                                                } else {
                                                    R.string.library_categories_show_hidden
                                                },
                                            ),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (entryFlow == null) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(YSpace.xxl),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
        } else if (entries.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyShelf(
                    busy = busy,
                    guideBusy = guideBusy,
                    backupBusy = backupBusy,
                    report = report,
                    message = message,
                    backupStatus = backupStatus,
                    onChooseFolder = { chooseFolder.launch(null) },
                    onRestoreBackup = {
                        importBackup.launch(
                            arrayOf(
                                "application/json",
                                "text/plain",
                                "application/octet-stream",
                            ),
                        )
                    },
                    onBrowse = onBrowse,
                    onStartGuide = { startGuide() },
                )
            }
        } else {
            if (
                continueReading.isNotEmpty() &&
                query.isBlank() &&
                filter == LibraryFilter.All &&
                activeCategory == null &&
                !selectionMode
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        YSectionHeader(
                            title = stringResource(R.string.library_continue_reading),
                            supporting = stringResource(R.string.library_continue_supporting),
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
                // The bar subtitle already carries the total, so the shelf header
                // only speaks when a query narrowed the result.
                YSectionHeader(
                    title = stringResource(
                        if (query.isBlank()) R.string.library_your_shelf else R.string.library_search_results,
                    ),
                    supporting = if (query.isNotBlank()) {
                        pluralStringResource(R.plurals.matching_count, visible.size, visible.size)
                    } else {
                        null
                    },
                )
            }

            if (report != null || message != null || backupStatus != null || checkStatus != null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        if (checkStatus != null) {
                            StatusText(checkStatus.orEmpty(), isError = false)
                        }
                        if (report != null) {
                            StatusText(reportLabel(report!!), isError = false)
                        }
                        if (message != null) {
                            StatusText(message.orEmpty(), isError = true)
                        }
                        if (backupStatus != null) {
                            StatusText(backupStatus.orEmpty(), isError = false)
                        }
                    }
                }
            }

            if (visible.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    if (query.isBlank() && filter != LibraryFilter.All) {
                        YEmptyState(
                            title = filterEmptyTitle(filter),
                            body = filterEmptyBody(filter),
                            actionLabel = stringResource(R.string.library_show_all),
                            onAction = { filterIndex = LibraryFilter.All.ordinal },
                        )
                    } else {
                        Column {
                            YEmptyState(
                                title = stringResource(R.string.library_no_matches_title),
                                body = stringResource(
                                    R.string.library_no_matches_body,
                                    query.trim(),
                                ),
                                actionLabel = stringResource(R.string.action_clear_search),
                                onAction = { query = "" },
                            )
                            if (query.isNotBlank()) {
                                YActionButton(
                                    label = stringResource(
                                        R.string.library_search_sources,
                                        query.trim(),
                                    ),
                                    onClick = { onSearchSources(query.trim()) },
                                    icon = Icons.Rounded.Search,
                                    style = YActionStyle.Tonal,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = YSpace.gutter),
                                )
                            }
                        }
                    }
                }
            } else {
                items(visible, key = { it.manga.id }) { entry ->
                    ShelfItem(
                        entry = entry,
                        layout = layout,
                        seenAt = seenChapters[entry.manga.id] ?: 0L,
                        selected = entry.manga.id in selection,
                        onLongClick = { toggleSelection(entry.manga.id) },
                        // Toggling grid↔list moves the cards, it does not rebuild
                        // them: the lazy grid animates the placement instead of
                        // snapping. One system animation, no stagger per row.
                        modifier = Modifier.animateItem(),
                        onClick = {
                            if (selectionMode) toggleSelection(entry.manga.id) else onOpen(entry.manga.id)
                        },
                    )
                }
            }
        }
    }

    if (assignCategories && selectionMode) {
        CategoryAssignDialog(
            categories = categories,
            assignments = assignments,
            selected = selection,
            onToggle = { category, checked ->
                val ids = selection.toList()
                scope.launch {
                    if (checked) {
                        Graph.library.addToCategory(ids, category.id)
                    } else {
                        Graph.library.removeFromCategory(ids, category.id)
                    }
                }
            },
            onCreate = { name -> scope.launch { Graph.library.createCategory(name) } },
            onDismiss = { assignCategories = false },
        )
    }
    if (manageCategories) {
        CategoryManagerDialog(
            categories = categories,
            onCreate = { name -> scope.launch { Graph.library.createCategory(name) } },
            onRename = { id, name -> scope.launch { Graph.library.renameCategory(id, name) } },
            onHidden = { id, hidden -> scope.launch { Graph.library.setCategoryHidden(id, hidden) } },
            onDelete = { id -> scope.launch { Graph.library.deleteCategory(id) } },
            onDismiss = { manageCategories = false },
        )
    }
    val restore = pendingRestore
    if (restore != null) {
        val preview = restore.second
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text(stringResource(R.string.library_restore_preview_title)) },
            text = {
                Column {
                    Text(
                        stringResource(
                            R.string.library_restore_preview_titles,
                            preview.newTitles,
                            preview.updatedTitles,
                        ),
                    )
                    Spacer(Modifier.height(YSpace.xs))
                    Text(stringResource(R.string.library_restore_preview_chapters, preview.chapters))
                    if (preview.newCategories > 0) {
                        Spacer(Modifier.height(YSpace.xs))
                        Text(
                            stringResource(
                                R.string.library_restore_preview_categories,
                                preview.newCategories,
                            ),
                        )
                    }
                    Spacer(Modifier.height(YSpace.sm))
                    Text(
                        text = stringResource(R.string.library_restore_preview_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { confirmRestore() }) {
                    Text(stringResource(R.string.library_restore_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun ShelfItem(
    entry: LibraryEntry,
    layout: LibraryLayout,
    seenAt: Long,
    selected: Boolean,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val extensionRevision by Graph.extensionRevision.collectAsState()
    val sources = remember(extensionRevision) { Graph.sources().all() }
    val source = remember(entry.manga.sourceId, sources) {
        sourceLabel(
            sourceId = entry.manga.sourceId,
            fallback = sources.firstOrNull { it.id == entry.manga.sourceId }?.name ?: entry.manga.sourceId,
        )
    }
    val total = entry.totalChapters
    val read = entry.readChapters
    val progressLabel = if (total > 0) {
        stringResource(R.string.library_progress, read, total)
    } else {
        null
    }
    val progress = entry.progress
    val favoriteDescription = if (entry.manga.favorite) {
        stringResource(R.string.library_favorite_desc)
    } else {
        null
    }
    // Opening the title clears this; until then it says "chapters arrived since
    // your last visit", which is a different claim from "unread".
    val newBadge = if (
        hasNewChapters(
            latestUpload = entry.latestChapterAt,
            unreadChapters = entry.unreadChapters,
            seenAt = seenAt,
        )
    ) {
        stringResource(R.string.library_new_badge)
    } else {
        null
    }

    if (layout == LibraryLayout.Grid) {
        MangaCard(
            modifier = modifier,
            title = entry.manga.title,
            coverUrl = entry.manga.coverUrl,
            source = source,
            supporting = entry.manga.author,
            progressLabel = progressLabel,
            progress = progress,
            favorite = entry.manga.favorite,
            favoriteDescription = favoriteDescription,
            newBadge = newBadge,
            selected = selected,
            onLongClick = onLongClick,
            onClick = onClick,
        )
    } else {
        MangaRow(
            modifier = modifier,
            title = entry.manga.title,
            coverUrl = entry.manga.coverUrl,
            source = source,
            supporting = entry.manga.author,
            progressLabel = progressLabel,
            progress = progress,
            favorite = entry.manga.favorite,
            favoriteDescription = favoriteDescription,
            newBadge = newBadge,
            selected = selected,
            onLongClick = onLongClick,
            onClick = onClick,
        )
    }
}

@Composable
private fun StatusText(text: String, isError: Boolean) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = YSpace.sm),
    )
}

@Composable
private fun EmptyShelf(
    busy: Boolean,
    guideBusy: Boolean,
    backupBusy: Boolean,
    report: ImportReport?,
    message: String?,
    backupStatus: String?,
    onChooseFolder: () -> Unit,
    onRestoreBackup: () -> Unit,
    onBrowse: () -> Unit,
    onStartGuide: () -> Unit,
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
                    text = stringResource(R.string.library_empty_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(YSpace.xs))
                Text(
                    text = stringResource(R.string.library_empty_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(YSpace.lg))
                YActionButton(
                    label = stringResource(
                        if (busy) R.string.library_scanning else R.string.library_choose_my_folder,
                    ),
                    onClick = onChooseFolder,
                    icon = Icons.Rounded.FolderOpen,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy && !guideBusy && !backupBusy,
                    loading = busy,
                )
                Spacer(Modifier.height(YSpace.sm))
                YActionButton(
                    label = stringResource(R.string.library_restore_backup),
                    onClick = onRestoreBackup,
                    icon = Icons.Rounded.Restore,
                    style = YActionStyle.Tonal,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy && !guideBusy && !backupBusy,
                    loading = backupBusy,
                )
                Spacer(Modifier.height(YSpace.sm))
                YActionButton(
                    label = stringResource(R.string.library_browse_sources),
                    onClick = onBrowse,
                    style = YActionStyle.Quiet,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy && !guideBusy && !backupBusy,
                )
                Spacer(Modifier.height(YSpace.sm))
                YActionButton(
                    label = stringResource(R.string.library_open_guide),
                    onClick = onStartGuide,
                    icon = Icons.Rounded.AutoStories,
                    style = YActionStyle.Quiet,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !busy && !guideBusy && !backupBusy,
                    loading = guideBusy,
                )
                if (report != null) {
                    Spacer(Modifier.height(YSpace.md))
                    Text(
                        text = reportLabel(report),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                    )
                }
                if (backupStatus != null) {
                    Spacer(Modifier.height(YSpace.sm))
                    Text(
                        text = backupStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                if (message != null) {
                    Spacer(Modifier.height(YSpace.sm))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                        textAlign = TextAlign.Center,
                    )
                }
            }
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
                        entry.chapterRead -> stringResource(R.string.library_finished_read_again)
                        total > 0 -> stringResource(
                            R.string.library_progress,
                            (page + 1).coerceAtMost(total),
                            total,
                        )
                        else -> stringResource(R.string.library_continue)
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.primary,
                    maxLines = 1,
                )
            }
            if (!entry.chapterRead && total > 0) {
                Spacer(Modifier.height(YSpace.xs))
                YProgressBar(fraction = fraction)
            }
        }
    }
}

@Composable
private fun librarySubtitle(
    count: Int,
    visible: Int,
    query: String,
    filtered: Boolean,
    busy: Boolean,
    loading: Boolean,
): String = when {
    busy -> stringResource(R.string.library_subtitle_scanning)
    loading -> stringResource(R.string.library_subtitle_loading)
    count == 0 -> stringResource(R.string.library_subtitle_none)
    query.isNotBlank() || filtered -> stringResource(R.string.library_visible_of, visible, count)
    else -> pluralStringResource(R.plurals.title_count, count, count)
}

@Composable
private fun LibraryFilter.label(): String = stringResource(
    when (this) {
        LibraryFilter.All -> R.string.library_filter_all
        LibraryFilter.Unread -> R.string.library_filter_unread
        LibraryFilter.Favorites -> R.string.library_filter_favorites
    },
)

@Composable
private fun filterEmptyTitle(filter: LibraryFilter): String = stringResource(
    when (filter) {
        LibraryFilter.Unread -> R.string.library_filter_unread_empty_title
        LibraryFilter.Favorites -> R.string.library_filter_favorites_empty_title
        LibraryFilter.All -> R.string.library_no_matches_title
    },
)

@Composable
private fun filterEmptyBody(filter: LibraryFilter): String = stringResource(
    when (filter) {
        LibraryFilter.Unread -> R.string.library_filter_unread_empty_body
        LibraryFilter.Favorites -> R.string.library_filter_favorites_empty_body
        LibraryFilter.All -> R.string.library_no_matches_body
    },
)

@Composable
private fun reportLabel(report: ImportReport): String {
    if (report.titles == 0 && report.failures.isEmpty()) {
        return stringResource(R.string.library_import_none)
    }
    val titles = pluralStringResource(R.plurals.title_count, report.titles, report.titles)
    val chapters = pluralStringResource(R.plurals.chapter_count, report.chapters, report.chapters)
    return if (report.failures.isEmpty()) {
        stringResource(R.string.library_import_summary, titles, chapters)
    } else {
        val failures = pluralStringResource(
            R.plurals.failure_count,
            report.failures.size,
            report.failures.size,
        )
        stringResource(R.string.library_import_summary_failed, titles, chapters, failures)
    }
}

@Composable
private fun LibrarySort.label(): String = stringResource(
    when (this) {
        LibrarySort.Title -> R.string.library_sort_title
        LibrarySort.RecentlyRead -> R.string.library_sort_recent_read
        LibrarySort.RecentlyAdded -> R.string.library_sort_recent_added
    },
)

private enum class LibraryLayout { Grid, List }

/**
 * Assigns the selected titles to categories. A checkbox means "every selected
 * title is in this category"; toggling it adds or removes all of them at once.
 * A category can be created here without leaving the shelf.
 */
@Composable
private fun CategoryAssignDialog(
    categories: List<CategoryEntity>,
    assignments: List<MangaCategoryEntity>,
    selected: Set<Long>,
    onToggle: (CategoryEntity, Boolean) -> Unit,
    onCreate: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.library_categories_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (categories.isEmpty()) {
                    Text(
                        text = stringResource(R.string.library_categories_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                categories.forEach { category ->
                    val checked = selected.isNotEmpty() && selected.all { id ->
                        assignments.any { it.mangaId == id && it.categoryId == category.id }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggle(category, !checked) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { onToggle(category, it) },
                        )
                        Text(
                            text = category.name,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(YSpace.sm))
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.library_category_new_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = {
                        if (newName.isNotBlank()) {
                            onCreate(newName.trim())
                            newName = ""
                        }
                    },
                    enabled = newName.isNotBlank(),
                ) {
                    Text(stringResource(R.string.library_category_new_create))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

/** Create, rename, hide, or delete categories. Deleting never touches titles. */
@Composable
private fun CategoryManagerDialog(
    categories: List<CategoryEntity>,
    onCreate: (String) -> Unit,
    onRename: (Long, String) -> Unit,
    onHidden: (Long, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<Long?>(null) }
    var editName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.library_manage_categories)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (categories.isEmpty()) {
                    Text(
                        text = stringResource(R.string.library_categories_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                categories.forEach { category ->
                    if (editingId == category.id) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = editName,
                                onValueChange = { editName = it },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = {
                                    if (editName.isNotBlank()) {
                                        onRename(category.id, editName.trim())
                                        editingId = null
                                    }
                                },
                                enabled = editName.isNotBlank(),
                            ) {
                                Text(stringResource(R.string.library_category_save))
                            }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = category.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Switch(
                                        checked = category.hidden,
                                        onCheckedChange = { onHidden(category.id, it) },
                                    )
                                    Spacer(Modifier.width(YSpace.sm))
                                    Text(
                                        text = stringResource(R.string.library_category_hidden),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            TextButton(
                                onClick = {
                                    editingId = category.id
                                    editName = category.name
                                },
                            ) {
                                Text(stringResource(R.string.library_category_rename))
                            }
                            YIconButton(
                                icon = Icons.Rounded.DeleteOutline,
                                label = stringResource(R.string.library_category_delete),
                                onClick = { onDelete(category.id) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(YSpace.sm))
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.library_category_new_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = {
                        if (newName.isNotBlank()) {
                            onCreate(newName.trim())
                            newName = ""
                        }
                    },
                    enabled = newName.isNotBlank(),
                ) {
                    Text(stringResource(R.string.library_category_new_create))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}
