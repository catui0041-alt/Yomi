package app.yomi.ui.manga

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yomi.Graph
import app.yomi.R
import app.yomi.data.ChapterEntity
import app.yomi.data.ChapterOrder
import app.yomi.data.MangaEntity
import app.yomi.data.filterChapters
import app.yomi.data.orderChapters
import app.yomi.download.NO_SPACE_REASON
import app.yomi.download.downloadKey
import app.yomi.data.newChapterUrls
import app.yomi.data.resumeChapter
import app.yomi.source.SManga
import app.yomi.design.YActionButton
import app.yomi.design.YActionStyle
import app.yomi.design.YBadge
import app.yomi.design.YCover
import app.yomi.design.YIconButton
import app.yomi.design.YRadius
import app.yomi.design.YRule
import app.yomi.design.YSpace
import app.yomi.design.YSize
import app.yomi.design.YTopBar
import app.yomi.ui.common.sourceBadge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One title: cover, facts, and its chapter list.
 *
 * The primary action is not "open" but "continue". A title can have a hundred
 * chapters, so the resume target is the chapter with the newest reading
 * timestamp — not the first unread one. Re-reading chapter 2 must not send
 * someone back to chapter 50.
 */
@Composable
fun MangaScreen(
    mangaId: Long,
    onOpenChapter: (String) -> Unit,
    onBack: () -> Unit,
) {
    var manga by remember { mutableStateOf<MangaEntity?>(null) }
    val extensionRevision by Graph.extensionRevision.collectAsState()
    val sources = remember(extensionRevision) { Graph.sources().all() }
    val chapters by Graph.library.observeChapters(mangaId).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var refreshing by remember { mutableStateOf(false) }
    var refreshNote by remember { mutableStateOf<String?>(null) }
    var refreshError by remember { mutableStateOf<String?>(null) }
    var inLibrary by remember { mutableStateOf(false) }
    var favorite by remember { mutableStateOf(false) }
    // Download state is kept outside the database on purpose: the files are the
    // truth, and this is only a view of them that is refreshed when they change.
    val queue by Graph.downloaderQueue.state.collectAsState()
    var storedReload by remember { mutableStateOf(0) }
    var downloadedUrls by remember { mutableStateOf<Set<String>>(emptySet()) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var chapterQuery by rememberSaveable { mutableStateOf("") }
    var newestFirst by rememberSaveable { mutableStateOf(false) }
    val visibleChapters = remember(chapters, chapterQuery, newestFirst) {
        orderChapters(
            filterChapters(chapters, chapterQuery),
            if (newestFirst) ChapterOrder.NewestFirst else ChapterOrder.OldestFirst,
        )
    }

    LaunchedEffect(mangaId) {
        manga = Graph.library.manga(mangaId)
        inLibrary = manga?.inLibrary == true
        favorite = manga?.favorite == true
    }

    // Opening a title is what "seen" means. The shelf badge is about chapters
    // that arrived since the last visit, so it clears here and nowhere else —
    // a background refresh must not silently mark news as read.
    LaunchedEffect(mangaId, chapters) {
        if (chapters.isNotEmpty()) Graph.chapterNews.markSeen(mangaId, chapters)
    }

    val resume = remember(chapters) { resumeChapter(chapters) }

    // Listing the downloaded chapters touches the disk, so it happens off the
    // main thread and only when the chapter list or the answers change.
    LaunchedEffect(mangaId, chapters, queue.isIdle, storedReload) {
        downloadedUrls = if (chapters.isEmpty()) {
            emptySet()
        } else {
            withContext(Dispatchers.IO) {
                Graph.downloads.completedChapters(mangaId, chapters.map { it.url })
            }
        }
    }

    // Queueing never blocks the screen: the manager runs the work and the row
    // reads its progress back from the shared queue state.
    fun startDownload(chapter: ChapterEntity) {
        val title = manga ?: return
        Graph.downloaderQueue.enqueue(title, listOf(chapter))
    }

    fun startUnreadDownloads() {
        val title = manga ?: return
        Graph.downloaderQueue.enqueue(title, chapters.filter { !it.read })
    }

    fun removeDownload(chapter: ChapterEntity) {
        Graph.downloaderQueue.cancel(mangaId, chapter.url)
        scope.launch {
            withContext(Dispatchers.IO) { Graph.downloads.remove(mangaId, chapter.url) }
            storedReload++
        }
    }

    // One source round-trip, then the repository merges it. Read state, page
    // counts and reading time are preserved there, so a refresh cannot undo what
    // the reader already did.
    fun refreshChapters() {
        val title = manga ?: return
        if (refreshing) return
        scope.launch {
            refreshing = true
            refreshNote = null
            refreshError = null
            try {
                val source = sources.firstOrNull { it.id == title.sourceId }
                    ?: error(context.getString(R.string.reader_source_missing, title.sourceId))
                val incoming = withContext(Dispatchers.IO) {
                    source.chapters(
                        SManga(
                            url = title.url,
                            title = title.title,
                            author = title.author,
                            description = title.description,
                            coverUrl = title.coverUrl,
                        ),
                    )
                }
                val arrived = newChapterUrls(chapters, incoming)
                Graph.library.saveChapters(
                    incoming.map { chapter ->
                        ChapterEntity(
                            mangaId = mangaId,
                            url = chapter.url,
                            name = chapter.name,
                            number = chapter.number,
                            uploadedAt = chapter.uploadedAt,
                        )
                    },
                )
                refreshNote = if (arrived.isEmpty()) {
                    context.getString(R.string.manga_refresh_none)
                } else {
                    context.resources.getQuantityString(
                        R.plurals.manga_refresh_new,
                        arrived.size,
                        arrived.size,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                refreshError = context.getString(
                    R.string.manga_refresh_failed,
                    failure.message ?: context.getString(R.string.error_unknown),
                )
            } finally {
                refreshing = false
            }
        }
    }

    // The bar is drawn over the list instead of inside it: the title stays
    // reachable at chapter 80, and the body below never repeats it.
    val topBar: @Composable () -> Unit = {
        YTopBar(
            title = manga?.title.orEmpty(),
            subtitle = manga?.author,
            leading = {
                YIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    label = stringResource(R.string.manga_back),
                    onClick = onBack,
                )
            },
            actions = {
                YIconButton(
                    icon = Icons.Rounded.Refresh,
                    label = stringResource(R.string.manga_refresh),
                    enabled = !refreshing && manga != null,
                    onClick = { refreshChapters() },
                )
                YIconButton(
                    icon = if (favorite) {
                        Icons.Rounded.Favorite
                    } else {
                        Icons.Rounded.FavoriteBorder
                    },
                    label = stringResource(
                        if (favorite) {
                            R.string.manga_favorite_remove
                        } else {
                            R.string.manga_favorite_add
                        },
                    ),
                    tint = if (favorite) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    onClick = {
                        val next = !favorite
                        favorite = next
                        scope.launch { Graph.library.setFavorite(mangaId, next) }
                    },
                )
            },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        LazyColumn(
            contentPadding = PaddingValues(top = YSize.topBar, bottom = YSpace.pageBottom),
            modifier = Modifier
                .fillMaxSize()
                .testTag("manga-chapters"),
        ) {
            if (refreshing || refreshError != null || refreshNote != null) {
                item {
                    val note = when {
                        refreshing -> stringResource(R.string.manga_refresh_running)
                        refreshError != null -> refreshError!!
                        else -> refreshNote!!
                    }
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (refreshError != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(
                            start = YSpace.gutter,
                            end = YSpace.gutter,
                            top = YSpace.sm,
                        ),
                    )
                }
            }

            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                                    MaterialTheme.colorScheme.background,
                                ),
                            ),
                        )
                        .padding(horizontal = YSpace.gutter, vertical = YSpace.lg),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            YCover(
                                url = manga?.coverUrl,
                                contentDescription = manga?.title,
                                modifier = Modifier.width(YSize.coverWidth * 0.90f),
                            )
                            Spacer(Modifier.width(YSpace.lg))
                            Column(modifier = Modifier.weight(1f)) {
                                YBadge(
                                    text = sourceBadge(manga?.sourceId.orEmpty()),
                                    accent = true,
                                )
                                Spacer(Modifier.height(YSpace.sm))
                                Text(
                                    text = chapterSummary(chapters),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.height(YSpace.md))
                        if (resume != null) {
                            YActionButton(
                                label = resumeLabel(resume),
                                onClick = { onOpenChapter(resume.url) },
                                icon = Icons.Rounded.PlayArrow,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(YSpace.sm))
                        }
                        YActionButton(
                            label = stringResource(
                                if (inLibrary) {
                                    R.string.manga_remove_library
                                } else {
                                    R.string.manga_add_library
                                },
                            ),
                            onClick = {
                                val next = !inLibrary
                                inLibrary = next
                                scope.launch { Graph.library.setInLibrary(mangaId, next) }
                            },
                            icon = if (inLibrary) {
                                Icons.Rounded.RemoveCircleOutline
                            } else {
                                Icons.Rounded.LibraryAdd
                            },
                            style = YActionStyle.Tonal,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            if (!manga?.description.isNullOrBlank()) {
                item {
                    Text(
                        text = manga?.description.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = YSpace.gutter),
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = YSpace.gutter,
                            end = YSpace.gutter,
                            top = YSpace.section,
                            bottom = YSpace.sm,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.manga_chapters),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    YIconButton(
                        icon = Icons.AutoMirrored.Rounded.Sort,
                        label = stringResource(
                            if (newestFirst) R.string.manga_sort_oldest else R.string.manga_sort_newest,
                        ),
                        onClick = { newestFirst = !newestFirst },
                    )
                    YIconButton(
                        icon = if (searchOpen) Icons.Rounded.Close else Icons.Rounded.Search,
                        label = stringResource(
                            if (searchOpen) R.string.manga_search_close else R.string.manga_search_chapters,
                        ),
                        onClick = {
                            searchOpen = !searchOpen
                            if (!searchOpen) chapterQuery = ""
                        },
                    )
                    YIconButton(
                        icon = Icons.Rounded.Download,
                        label = stringResource(R.string.manga_download_unread),
                        enabled = chapters.any { !it.read },
                        onClick = { startUnreadDownloads() },
                    )
                    YIconButton(
                        icon = Icons.Rounded.DoneAll,
                        label = stringResource(R.string.manga_mark_all_read),
                        enabled = chapters.any { !it.read },
                        onClick = { scope.launch { Graph.library.markAllChaptersRead(mangaId) } },
                    )
                    Text(
                        text = stringResource(
                            R.string.manga_read_summary,
                            chapters.count { it.read },
                            chapters.size,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (searchOpen) {
                item {
                    OutlinedTextField(
                        value = chapterQuery,
                        onValueChange = { chapterQuery = it },
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.manga_search_hint)) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = YSpace.gutter, vertical = YSpace.sm)
                            .testTag("manga-chapter-search"),
                    )
                }
            }

            if (chapters.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.manga_no_chapters_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = YSpace.gutter),
                    )
                }
            } else if (visibleChapters.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.manga_no_chapter_matches, chapterQuery.trim()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = YSpace.gutter),
                    )
                }
            }

            items(visibleChapters, key = { it.url }) { chapter ->
                val key = downloadKey(mangaId, chapter.url)
                ChapterRow(
                    chapter = chapter,
                    current = chapter.url == resume?.url && !chapter.read,
                    downloading = queue.active[key]?.let { queue.progress[key] ?: (0 to 0) },
                    downloaded = chapter.url in downloadedUrls,
                    downloadFailure = queue.failures[key],
                    onClick = { onOpenChapter(chapter.url) },
                    onSetRead = { read ->
                        scope.launch {
                            Graph.library.setChapterRead(mangaId, chapter.url, read)
                        }
                    },
                    onDownload = { startDownload(chapter) },
                    onRemoveDownload = { removeDownload(chapter) },
                )
            }
        }

        // Opaque and drawn after the list, so a chapter scrolling underneath
        // never shows through the title.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background),
        ) {
            topBar()
        }
    }
}

@Composable
private fun ChapterRow(
    chapter: ChapterEntity,
    current: Boolean,
    downloading: Pair<Int, Int>?,
    downloaded: Boolean,
    downloadFailure: String?,
    onClick: () -> Unit,
    onSetRead: (Boolean) -> Unit,
    onDownload: () -> Unit,
    onRemoveDownload: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = YSpace.gutter, vertical = YSpace.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = chapter.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                        color = if (chapter.read) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    if (current) {
                        Spacer(Modifier.width(YSpace.sm))
                        YBadge(text = stringResource(R.string.badge_resume), accent = true)
                    }
                }
                val progress = when {
                    chapter.read -> null
                    chapter.totalPages > 0 && chapter.lastPageRead > 0 -> stringResource(
                        R.string.manga_chapter_progress,
                        (chapter.lastPageRead + 1).coerceAtMost(chapter.totalPages),
                        chapter.totalPages,
                    )

                    chapter.lastPageRead > 0 -> stringResource(
                        R.string.manga_resume_page,
                        chapter.lastPageRead + 1,
                    )

                    else -> null
                }
                if (progress != null) {
                    Text(
                        text = progress,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (current) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                val failureText = downloadFailure?.let { reason ->
                    if (reason == NO_SPACE_REASON) {
                        stringResource(R.string.manga_download_no_space)
                    } else {
                        reason
                    }
                }
                val downloadLabel = when {
                    downloading != null -> stringResource(
                        R.string.manga_download_progress,
                        downloading.first,
                        downloading.second,
                    )

                    failureText != null -> stringResource(
                        R.string.manga_download_failed,
                        failureText,
                    )

                    downloaded -> stringResource(R.string.manga_download_complete)
                    else -> null
                }
                if (downloadLabel != null) {
                    Text(
                        text = downloadLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            downloadFailure != null -> MaterialTheme.colorScheme.error
                            downloaded -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
            if (chapter.read) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = stringResource(R.string.manga_read_desc),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
            Box {
                YIconButton(
                    icon = Icons.Rounded.MoreVert,
                    label = stringResource(R.string.manga_chapter_actions),
                    onClick = { menu = true },
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (chapter.read) {
                                        R.string.manga_mark_unread
                                    } else {
                                        R.string.manga_mark_read
                                    },
                                ),
                            )
                        },
                        onClick = {
                            menu = false
                            onSetRead(!chapter.read)
                        },
                    )
                    if (downloaded) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.manga_download_remove)) },
                            onClick = {
                                menu = false
                                onRemoveDownload()
                            },
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.manga_download_chapter)) },
                            enabled = downloading == null,
                            onClick = {
                                menu = false
                                onDownload()
                            },
                        )
                    }
                }
            }
        }
        YRule(modifier = Modifier.padding(start = YSpace.gutter))
    }
}

@Composable
private fun resumeLabel(chapter: ChapterEntity): String = stringResource(
    when {
        chapter.read -> R.string.manga_resume_read_again
        chapter.lastPageRead > 0 -> R.string.manga_resume_continue
        else -> R.string.manga_resume_start
    },
)

@Composable
private fun chapterSummary(chapters: List<ChapterEntity>): String {
    if (chapters.isEmpty()) return stringResource(R.string.manga_no_chapters)
    val total = pluralStringResource(R.plurals.chapter_count, chapters.size, chapters.size)
    val unread = chapters.count { !it.read }
    if (unread == 0) return total
    val unreadLabel = pluralStringResource(R.plurals.manga_unread_count, unread, unread)
    return stringResource(R.string.manga_chapters_summary, total, unreadLabel)
}
