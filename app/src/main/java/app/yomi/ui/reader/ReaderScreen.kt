package app.yomi.ui.reader

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.ViewStream
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.yomi.Graph
import app.yomi.R
import app.yomi.data.ChapterEntity
import app.yomi.data.MangaEntity
import app.yomi.data.ReaderBackground
import app.yomi.data.ReaderSettings
import app.yomi.data.ReaderSettingsStore
import app.yomi.data.ReadingDirection
import app.yomi.data.selectDirection
import app.yomi.data.toggleDirection
import app.yomi.design.YIconButton
import app.yomi.design.YRadius
import app.yomi.design.YRule
import app.yomi.design.YSpace
import app.yomi.design.YSize
import app.yomi.source.SChapter
import app.yomi.source.SPage
import coil.compose.SubcomposeAsyncImage
import coil.imageLoader
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The reader.
 *
 * One source of truth for layout: [ReaderSettings.direction] decides vertical vs
 * horizontal, LTR vs RTL, and — with [ReaderSettings.twoPagesInLandscape] — whether
 * landscape pairs pages. Nothing else in the screen changes with it.
 *
 * Progress is written as the user moves; a chapter is marked read only when its
 * last page is actually visible. In paired mode the spread's *last* page is the
 * recorded one, otherwise the final spread would never complete the chapter.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    mangaId: Long,
    chapterUrl: String,
    onBack: () -> Unit,
    onOpenChapter: (String) -> Unit = {},
) {
    val settings by Graph.readerSettings.settings.collectAsState()
    val extensionRevision by Graph.extensionRevision.collectAsState()
    val sources = remember(extensionRevision) { Graph.sources().all() }
    val context = LocalContext.current
    val view = LocalView.current

    var manga by remember { mutableStateOf<MangaEntity?>(null) }
    var chapter by remember { mutableStateOf<ChapterEntity?>(null) }
    var chapters by remember { mutableStateOf<List<ChapterEntity>>(emptyList()) }
    var pages by remember { mutableStateOf<List<SPage>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retryLoad by remember(chapterUrl) { mutableIntStateOf(0) }
    // Only a failed page request is worth repeating. A removed title, chapter
    // or source would fail the same way on every attempt.
    var canRetryLoad by remember(chapterUrl) { mutableStateOf(false) }

    var chrome by remember { mutableStateOf(true) }
    var sheet by remember { mutableStateOf<ReaderSheet?>(null) }
    var showHint by remember(chapterUrl) { mutableStateOf(false) }
    // Only the current paged page can be zoomed. The value is the page (or
    // spread) index, so a neighbouring page resetting itself cannot clear the
    // zoom that belongs to the visible page.
    var zoomedPage by remember(chapterUrl) { mutableStateOf<Int?>(null) }
    val pagerScope = rememberCoroutineScope()

    // A reader is the one screen that should own the whole panel. The bars come
    // back with a middle tap; leaving the screen always restores them. The show
    // on dispose lives in a separate effect: if it were part of the chrome-keyed
    // effect, every tap that hides the bars would first show them for a frame.
    val activity = remember(context) { context.findActivity() }
    DisposableEffect(activity, view, chrome) {
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        if (chrome) {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.hide(WindowInsetsCompat.Type.systemBars())
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        onDispose { }
    }
    DisposableEffect(activity, view) {
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    DisposableEffect(activity) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    LaunchedEffect(mangaId, chapterUrl, retryLoad) {
        error = null
        canRetryLoad = false
        pages = null
        chapter = null
        zoomedPage = null

        val title = Graph.library.manga(mangaId)
        if (title == null) {
            error = context.getString(R.string.reader_title_gone)
            return@LaunchedEffect
        }
        manga = title

        val list = Graph.library.chapters(mangaId)
        chapters = list
        val current = list.firstOrNull { it.url == chapterUrl }
        if (current == null) {
            error = context.getString(R.string.reader_chapter_gone)
            return@LaunchedEffect
        }
        chapter = current

        // A downloaded chapter is read from disk and never asks the network,
        // and never needs its source installed. That is the whole point of
        // having downloaded it.
        val stored = withContext(Dispatchers.IO) {
            Graph.downloads.localPages(mangaId, chapterUrl)
        }
        if (stored != null) {
            pages = stored.mapIndexed { index, path -> SPage(index, path) }
            return@LaunchedEffect
        }

        val source = sources.firstOrNull { it.id == title.sourceId }
        if (source == null) {
            error = context.getString(R.string.reader_source_missing, title.sourceId)
            return@LaunchedEffect
        }

        pages = runCatching {
            withContext(Dispatchers.IO) {
                source.pages(
                    SChapter(
                        url = current.url,
                        name = current.name,
                        number = current.number,
                        uploadedAt = current.uploadedAt,
                    ),
                )
            }
        }.getOrElse {
            canRetryLoad = true
            error = context.getString(
                R.string.reader_open_failed,
                it.message ?: context.getString(R.string.error_unknown),
            )
            emptyList()
        }
    }

    val pageList = pages.orEmpty()

    val configuration = LocalConfiguration.current
    val landscape = configuration.screenWidthDp > configuration.screenHeightDp
    val paired = settings.twoPagesInLandscape &&
        landscape &&
        settings.horizontal &&
        pageList.size > 1
    val spreadList = remember(pageList.size, paired) {
        if (paired) spreads(pageList.size) else emptyList()
    }

    val pagerState = rememberPagerState(pageCount = {
        if (paired) spreadList.size.coerceAtLeast(1) else pageList.size.coerceAtLeast(1)
    })
    val listState = rememberLazyListState()

    // A jump, a direction switch or a rotation must not leave the pager locked
    // behind a zoomed page that is no longer on screen.
    LaunchedEffect(settings.horizontal, paired, pagerState.currentPage) {
        zoomedPage = null
    }

    // What the progress bar and the database call "the current page".
    val position = when {
        !settings.horizontal -> listState.firstVisibleItemIndex
        paired -> spreadList.getOrNull(pagerState.currentPage)?.last ?: 0
        else -> pagerState.currentPage
    }.coerceIn(0, pageList.lastIndex.coerceAtLeast(0))

    var pendingPage by remember(chapterUrl) { mutableStateOf<Int?>(null) }
    var ready by remember(chapterUrl) { mutableStateOf(false) }

    // The title screen promises "resume at page 12"; opening at page 1 would break
    // that promise and then overwrite the saved position with 0.
    LaunchedEffect(pageList.size, chapter?.url) {
        if (pageList.isEmpty() || ready) return@LaunchedEffect
        pendingPage = (chapter?.lastPageRead ?: 0).coerceIn(0, pageList.lastIndex)
    }

    // One jump routine for restore, direction changes, and layout changes, so the
    // three paths cannot drift apart.
    LaunchedEffect(pendingPage, paired, pageList.size, settings.horizontal) {
        val target = pendingPage ?: return@LaunchedEffect
        if (pageList.isEmpty()) return@LaunchedEffect
        val page = target.coerceIn(0, pageList.lastIndex)

        if (settings.horizontal) {
            pagerState.scrollToPage(if (paired) spreadIndexForPage(page, spreadList) else page)
        } else {
            listState.scrollToItem(page)
        }
        pendingPage = null
        ready = true
    }

    LaunchedEffect(position, ready, pendingPage, pageList.size) {
        if (ready && pendingPage == null && pageList.isNotEmpty()) {
            Graph.library.recordRead(
                mangaId = mangaId,
                chapterUrl = chapterUrl,
                page = position.coerceIn(0, pageList.lastIndex),
                total = pageList.size,
            )
        }
    }

    // Keep the next few pages warm so turning a page is not a blank rectangle.
    LaunchedEffect(position, pageList.size, paired) {
        if (pageList.isEmpty()) return@LaunchedEffect
        val last = (position + PREFETCH_AHEAD).coerceAtMost(pageList.lastIndex)
        for (index in (position + 1)..last) {
            pageList.getOrNull(index)?.let { page ->
                // Same headers and cache key as PageImage: a bare URL misses the
                // visible request, so the page would be fetched and decoded twice.
                context.imageLoader.enqueue(readerImageRequest(context, page.url))
            }
        }
    }

    val nextChapter = chapter?.let { current ->
        val index = chapters.indexOfFirst { it.url == current.url }
        if (index >= 0) chapters.getOrNull(index + 1) else null
    }

    val jumpTo = { target: Int ->
        pendingPage = target.coerceIn(0, pageList.lastIndex.coerceAtLeast(0))
    }
    val toggleDirection = {
        if (pageList.isNotEmpty()) jumpTo(position)
        Graph.readerSettings.update { it.toggleDirection() }
    }
    val selectDirection = { next: ReadingDirection ->
        if (next != settings.direction) {
            if (pageList.isNotEmpty()) jumpTo(position)
            Graph.readerSettings.update { it.selectDirection(next) }
        }
    }

    // Teach the one gesture that is not discoverable, once per chapter. The text
    // stays out of the way of the page and never blocks a tap.
    LaunchedEffect(pageList.isNotEmpty()) {
        if (pageList.isNotEmpty()) {
            showHint = true
            delay(2_800)
            showHint = false
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(settings.background.surface())) {
        val contentModifier = Modifier
            .fillMaxSize()
            .testTag("reader-pages")
            .pointerInput(
                settings.horizontal,
                settings.rightToLeft,
                paired,
                pagerState.pageCount,
                zoomedPage,
            ) {
                detectTapGestures { offset ->
                    // A tap on a zoomed page belongs to the page: it only
                    // reveals the chrome, so an edge tap cannot throw away the
                    // zoom the reader just set up.
                    if (zoomedPage != null) {
                        chrome = !chrome
                        return@detectTapGestures
                    }
                    when (
                        readerTapAction(
                            x = offset.x,
                            width = size.width.toFloat(),
                            horizontal = settings.horizontal,
                            rightToLeft = settings.rightToLeft,
                        )
                    ) {
                        ReaderTap.Controls -> chrome = !chrome
                        ReaderTap.Next -> if (settings.horizontal) {
                            val target = (pagerState.currentPage + 1)
                                .coerceAtMost(pagerState.pageCount - 1)
                            if (target != pagerState.currentPage) {
                                pagerScope.launch { pagerState.animateScrollToPage(target) }
                            }
                        }

                        ReaderTap.Previous -> if (settings.horizontal) {
                            val target = (pagerState.currentPage - 1).coerceAtLeast(0)
                            if (target != pagerState.currentPage) {
                                pagerScope.launch { pagerState.animateScrollToPage(target) }
                            }
                        }
                    }
                }
            }

        when {
            error != null -> ReaderMessage(
                title = stringResource(R.string.reader_cannot_open),
                body = error.orEmpty(),
                actionLabel = stringResource(
                    if (canRetryLoad) R.string.action_retry else R.string.reader_back_to_chapters,
                ),
                onAction = { if (canRetryLoad) retryLoad++ else onBack() },
                actionIcon = if (canRetryLoad) {
                    Icons.Rounded.Refresh
                } else {
                    Icons.AutoMirrored.Rounded.ArrowBack
                },
                secondaryLabel = if (canRetryLoad) {
                    stringResource(R.string.reader_back_to_chapters)
                } else {
                    null
                },
                onSecondary = if (canRetryLoad) onBack else null,
            )

            pages == null -> ReaderLoading(title = chapter?.name ?: manga?.title.orEmpty())

            pageList.isEmpty() -> ReaderMessage(
                title = stringResource(R.string.reader_no_pages),
                body = stringResource(R.string.reader_no_pages_body),
                actionLabel = stringResource(R.string.reader_back_to_chapters),
                onAction = onBack,
            )

            settings.horizontal -> CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                // Page direction belongs to the chapter, not the interface locale.
                // The pager and spreads each apply the reader setting exactly once.
                HorizontalPager(
                    state = pagerState,
                    modifier = contentModifier,
                    reverseLayout = settings.rightToLeft,
                    // While a page is zoomed, a drag pans the page instead of
                    // turning it. Clearing the zoom restores page swipes.
                    userScrollEnabled = zoomedPage == null,
                ) { index ->
                    val current = pagerState.currentPage == index
                    if (paired) {
                        SpreadPage(
                            spread = spreadList.getOrNull(index),
                            pages = pageList,
                            rightToLeft = settings.rightToLeft,
                            current = current,
                            onZoomChanged = { zoomed ->
                                zoomedPage = if (zoomed) {
                                    index
                                } else {
                                    zoomedPage?.takeIf { it != index }
                                }
                            },
                        )
                    } else {
                        PageImage(
                            page = pageList.getOrNull(index),
                            modifier = Modifier.fillMaxSize(),
                            zoomable = true,
                            isCurrent = current,
                            onZoomChanged = { zoomed ->
                                zoomedPage = if (zoomed) {
                                    index
                                } else {
                                    zoomedPage?.takeIf { it != index }
                                }
                            },
                        )
                    }
                }
            }

            else -> LazyColumn(
                state = listState,
                modifier = contentModifier,
                verticalArrangement = Arrangement.spacedBy(settings.pageGapDp.dp),
            ) {
                items(pageList, key = { it.index }) { page ->
                    PageImage(
                        page = page,
                        modifier = Modifier.fillMaxWidth(),
                        reservePortrait = true,
                    )
                }
                if (nextChapter != null) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(YSpace.xl)) {
                            ReaderButton(
                                label = stringResource(
                                    R.string.reader_next_chapter_named,
                                    nextChapter.name,
                                ),
                                onClick = { onOpenChapter(nextChapter.url) },
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = chrome && error == null,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.78f))
                    .statusBarsPadding()
                    .padding(horizontal = YSpace.sm, vertical = YSpace.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                YIconButton(
                    icon = Icons.Rounded.Close,
                    label = stringResource(R.string.action_close),
                    onClick = onBack,
                    tint = Color.White,
                )
                Spacer(Modifier.width(YSpace.sm))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = chapter?.name ?: manga?.title.orEmpty(),
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = manga?.title.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                YIconButton(
                    icon = if (settings.horizontal) Icons.Rounded.ViewStream else Icons.Rounded.ViewCarousel,
                    label = stringResource(
                        if (settings.horizontal) {
                            R.string.reader_vertical_reading
                        } else {
                            R.string.reader_horizontal_reading
                        },
                    ),
                    onClick = toggleDirection,
                    tint = Color.White,
                )
            }
        }

        AnimatedVisibility(
            visible = chrome && pageList.isNotEmpty(),
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.78f))
                    .navigationBarsPadding()
                    .padding(horizontal = YSpace.md, vertical = YSpace.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(
                        R.string.reader_page_counter,
                        (position + 1).coerceAtMost(pageList.size),
                        pageList.size,
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(YRadius.pill))
                        .clickable(role = Role.Button) { sheet = ReaderSheet.Jump }
                        .padding(horizontal = YSpace.sm, vertical = YSpace.xs),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    YIconButton(
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        label = stringResource(R.string.reader_chapters),
                        onClick = { sheet = ReaderSheet.Chapters },
                        tint = Color.White,
                    )
                    YIconButton(
                        icon = Icons.Rounded.Tune,
                        label = stringResource(R.string.reader_display_settings),
                        onClick = { sheet = ReaderSheet.Display },
                        tint = Color.White,
                    )
                    if (nextChapter != null) {
                        YIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowForward,
                            label = stringResource(R.string.reader_next_chapter),
                            onClick = { onOpenChapter(nextChapter.url) },
                            tint = Color.White,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showHint && chrome && pageList.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 78.dp, start = YSpace.lg, end = YSpace.lg),
        ) {
            Text(
                text = stringResource(
                    when {
                        settings.horizontal && !paired -> R.string.reader_hint_horizontal_zoom
                        settings.horizontal -> R.string.reader_hint_horizontal
                        else -> R.string.reader_hint_vertical
                    },
                ),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.82f),
                modifier = Modifier
                    .clip(RoundedCornerShape(YRadius.pill))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = YSpace.md, vertical = YSpace.sm),
            )
        }
    }

    if (sheet != null) {
        ModalBottomSheet(
            onDismissRequest = { sheet = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            when (sheet) {
                ReaderSheet.Chapters -> ChaptersSheet(
                    chapters = chapters,
                    currentUrl = chapterUrl,
                    onPick = { url ->
                        sheet = null
                        onOpenChapter(url)
                    },
                )

                ReaderSheet.Display -> DisplaySheet(
                    settings = settings,
                    onDirection = selectDirection,
                    onTwoPages = { enabled ->
                        if (pageList.isNotEmpty()) jumpTo(position)
                        Graph.readerSettings.update { it.copy(twoPagesInLandscape = enabled) }
                    },
                    onGap = { gap ->
                        Graph.readerSettings.update { it.copy(pageGapDp = gap) }
                    },
                    onBackground = { background ->
                        Graph.readerSettings.update { it.copy(background = background) }
                    },
                )

                ReaderSheet.Jump -> JumpSheet(
                    currentPage = position + 1,
                    pageCount = pageList.size,
                    onGo = { page ->
                        sheet = null
                        jumpTo(readerJumpPage(page, pageList.size))
                    },
                )

                null -> Unit
            }
        }
    }
}

private const val PREFETCH_AHEAD = 3

private enum class ReaderSheet { Chapters, Display, Jump }

@Composable
private fun SpreadPage(
    spread: Spread?,
    pages: List<SPage>,
    rightToLeft: Boolean,
    current: Boolean,
    onZoomChanged: (Boolean) -> Unit,
) {
    if (spread == null) {
        Box(Modifier.fillMaxSize())
        return
    }
    if (spread.size == 1) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            PageImage(
                page = pages.getOrNull(spread.first),
                modifier = Modifier.fillMaxSize(),
                zoomable = true,
                isCurrent = current,
                onZoomChanged = onZoomChanged,
            )
        }
        return
    }
    // A two-page spread is one composed unit; zooming each half separately
    // would tear the spread apart. It keeps the fitted layout.
    Row(modifier = Modifier.fillMaxSize()) {
        displayOrder(spread, rightToLeft).forEach { index ->
            PageImage(
                page = pages.getOrNull(index),
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun PageImage(
    page: SPage?,
    modifier: Modifier = Modifier,
    reservePortrait: Boolean = false,
    zoomable: Boolean = false,
    isCurrent: Boolean = true,
    onZoomChanged: ((Boolean) -> Unit)? = null,
) {
    // A vertical page has no fixed height before its image arrives. Without a
    // placeholder the item measures to zero, so the spinner is invisible and the
    // list jumps when the image suddenly expands. Reserving a portrait frame
    // keeps the scroll position stable during loading.
    val stateModifier = if (reservePortrait) {
        Modifier.fillMaxWidth().aspectRatio(2f / 3f)
    } else {
        Modifier.fillMaxSize()
    }

    // Coil 2.7 has no AsyncImagePainter.restart(), so retrying means asking for a
    // fresh request: a changed memory-cache key makes the same file or URL load
    // again without duplicating the page in the cache under its normal key.
    val context = LocalContext.current
    var retry by remember(page?.url) { mutableIntStateOf(0) }
    val request = remember(page?.url, retry) {
        // Shared with the prefetcher, so extension headers and the retry key
        // cannot drift apart.
        readerImageRequest(context, page?.url.orEmpty(), retry)
    }

    val pageDescription = if (page != null) {
        stringResource(R.string.reader_page_description, page.index + 1)
    } else {
        null
    }

    // The image is fitted first and zoomed on top of that fit. Recording the
    // decoded size lets the pan bounds stop at the page edge instead of
    // wandering into the letterbox.
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var contentSize by remember(page?.url) { mutableStateOf(Size.Zero) }
    var zoom by remember(page?.url) { mutableStateOf(ReaderZoom()) }
    val frame = remember(viewport, contentSize) {
        ReaderZoomFrame(
            viewportWidth = viewport.width.toFloat(),
            viewportHeight = viewport.height.toFloat(),
            contentWidth = contentSize.width,
            contentHeight = contentSize.height,
        )
    }
    // Compose 1.9's transformable state does not expose the gesture centroid,
    // so read it in the Initial pass without consuming anything. If no
    // multi-touch centroid is available, zoom around the frame centre.
    val centroid = remember(page?.url) { floatArrayOf(Float.NaN, Float.NaN) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val focalX = centroid[0].takeIf { it.isFinite() } ?: (frame.viewportWidth / 2f)
        val focalY = centroid[1].takeIf { it.isFinite() } ?: (frame.viewportHeight / 2f)
        zoom = applyReaderZoom(
            state = zoom,
            zoomChange = zoomChange,
            panX = panChange.x,
            panY = panChange.y,
            centroidX = focalX,
            centroidY = focalY,
            frame = frame,
        )
    }
    // Recomposition is only needed when the page crosses the fit/zoomed
    // boundary; the layer itself reads scale and offset during drawing.
    val zoomed by remember(page?.url) { derivedStateOf { zoom.scale > READER_MIN_ZOOM } }
    val currentOnZoomChanged by rememberUpdatedState(onZoomChanged)
    LaunchedEffect(zoomed) { currentOnZoomChanged?.invoke(zoomed) }
    LaunchedEffect(isCurrent) {
        if (!isCurrent) zoom = ReaderZoom()
    }
    LaunchedEffect(frame) { zoom = clampReaderZoom(zoom, frame) }
    DisposableEffect(page?.url, zoomable) {
        onDispose {
            if (zoom.scale > READER_MIN_ZOOM) currentOnZoomChanged?.invoke(false)
        }
    }

    // canPan is the part that keeps the pager usable: at fit scale a one-finger
    // drag never passes touch slop here, so it reaches the pager; after a pinch
    // the same drag pans the page instead of turning it.
    val zoomModifier = if (zoomable) {
        Modifier
            .clipToBounds()
            .onSizeChanged { viewport = it }
            .graphicsLayer {
                scaleX = zoom.scale
                scaleY = zoom.scale
                translationX = zoom.offsetX
                translationY = zoom.offsetY
            }
            .pointerInput(page?.url) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.none { it.pressed }) {
                            centroid[0] = Float.NaN
                            centroid[1] = Float.NaN
                        } else {
                            val point = event.calculateCentroid(useCurrent = true)
                            if (point.isSpecified) {
                                centroid[0] = point.x
                                centroid[1] = point.y
                            }
                        }
                    }
                }
            }
            .transformable(
                state = transformState,
                canPan = { zoom.scale > READER_MIN_ZOOM },
            )
    } else {
        Modifier
    }

    SubcomposeAsyncImage(
        model = request,
        contentDescription = pageDescription,
        contentScale = ContentScale.Fit,
        modifier = modifier.then(zoomModifier),
        // The outer clip keeps the zoomed page inside its frame; letting Coil
        // clip first would cut the image at its unzoomed bounds.
        clipToBounds = !zoomable,
        onSuccess = { success ->
            if (zoomable) {
                val size = success.painter.intrinsicSize
                if (size.isSpecified && size.width > 0f && size.height > 0f) {
                    contentSize = size
                }
            }
        },
        loading = {
            Box(modifier = stateModifier, contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp,
                    color = Color(0xFF9AA0AA),
                )
            }
        },
        error = {
            Box(modifier = stateModifier, contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.reader_page_unavailable),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color(0xFF9AA0AA),
                    )
                    Text(
                        text = stringResource(R.string.reader_page_moved),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF6E747E),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(YSpace.sm))
                    Text(
                        text = stringResource(R.string.reader_retry_page),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color(0xFFB9C0CC),
                        modifier = Modifier
                            .clip(RoundedCornerShape(YRadius.pill))
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable(role = Role.Button) { retry++ }
                            .padding(horizontal = YSpace.md, vertical = YSpace.xs),
                    )
                }
            }
        },
    )
}

@Composable
private fun ReaderLoading(title: String) {
    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(YSpace.lg))
            Text(
                text = stringResource(R.string.reader_preparing_pages),
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
            )
            if (title.isNotBlank()) {
                Spacer(Modifier.height(YSpace.xs))
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.65f),
                )
            }
        }
    }
}

@Composable
private fun ReaderMessage(
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
    actionIcon: ImageVector = Icons.AutoMirrored.Rounded.ArrowBack,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.padding(YSpace.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = Color.White)
            Spacer(Modifier.height(YSpace.xs))
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(YSpace.lg))
            ReaderButton(label = actionLabel, onClick = onAction, leadingIcon = actionIcon)
            if (secondaryLabel != null && onSecondary != null) {
                Spacer(Modifier.height(YSpace.xs))
                Text(
                    text = secondaryLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(YRadius.pill))
                        .clickable(role = Role.Button, onClick = onSecondary)
                        .padding(horizontal = YSpace.md, vertical = YSpace.sm),
                )
            }
        }
    }
}

@Composable
private fun ReaderButton(
    label: String,
    onClick: () -> Unit,
    trailingIcon: Boolean = false,
    leadingIcon: ImageVector = Icons.AutoMirrored.Rounded.ArrowBack,
) {
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = YSize.touchTarget)
            .clip(RoundedCornerShape(YRadius.pill))
            .background(Color.White.copy(alpha = 0.12f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = YSpace.lg, vertical = YSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(YSpace.sm),
    ) {
        if (trailingIcon) {
            Text(text = label, style = MaterialTheme.typography.labelLarge, color = Color.White)
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
        } else {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
            Text(text = label, style = MaterialTheme.typography.labelLarge, color = Color.White)
        }
    }
}

@Composable
private fun ChaptersSheet(
    chapters: List<ChapterEntity>,
    currentUrl: String,
    onPick: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = YSpace.xl)) {
        Text(
            text = stringResource(R.string.reader_chapters),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = YSpace.gutter),
        )
        Text(
            text = pluralStringResource(
                R.plurals.reader_chapter_count,
                chapters.size,
                chapters.size,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = YSpace.gutter),
        )
        Spacer(Modifier.height(YSpace.md))
        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
            items(chapters, key = { it.url }) { item ->
                val current = item.url == currentUrl
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(item.url) }
                        .padding(horizontal = YSpace.gutter, vertical = YSpace.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (current) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        when {
                            current -> Text(
                                text = stringResource(R.string.reader_now_reading),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )

                            !item.read && item.lastPageRead > 0 -> Text(
                                text = stringResource(
                                    R.string.reader_resume_page,
                                    item.lastPageRead + 1,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (item.read) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = stringResource(R.string.action_read),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                YRule(modifier = Modifier.padding(start = YSpace.gutter))
            }
        }
    }
}

@Composable
private fun JumpSheet(
    currentPage: Int,
    pageCount: Int,
    onGo: (Int) -> Unit,
) {
    if (pageCount <= 0) return
    var target by remember(currentPage, pageCount) {
        mutableFloatStateOf(currentPage.coerceIn(1, pageCount).toFloat())
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = YSpace.gutter)
            .padding(bottom = YSpace.xxl),
    ) {
        Text(
            text = stringResource(R.string.reader_jump_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.height(YSpace.xs))
        Text(
            text = stringResource(R.string.reader_jump_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(YSpace.lg))
        Text(
            text = stringResource(
                R.string.reader_jump_value,
                target.roundToInt().coerceIn(1, pageCount),
                pageCount,
            ),
            style = MaterialTheme.typography.titleMedium,
        )
        if (pageCount > 1) {
            Slider(
                value = target,
                onValueChange = { target = it },
                valueRange = 1f..pageCount.toFloat(),
                steps = (pageCount - 2).coerceAtLeast(0),
            )
        }
        Spacer(Modifier.height(YSpace.md))
        ReaderButton(
            label = stringResource(R.string.reader_jump_go),
            onClick = { onGo(target.roundToInt()) },
            trailingIcon = true,
        )
    }
}

@Composable
private fun DisplaySheet(
    settings: ReaderSettings,
    onDirection: (ReadingDirection) -> Unit,
    onTwoPages: (Boolean) -> Unit,
    onGap: (Int) -> Unit,
    onBackground: (ReaderBackground) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = YSpace.gutter)
            .padding(bottom = YSpace.xxl),
    ) {
        Text(text = stringResource(R.string.reader_display), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(YSpace.xs))
        Text(
            text = stringResource(R.string.reader_applies_every_chapter),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(YSpace.lg))
        Text(
            text = stringResource(R.string.reader_reading_direction),
            style = MaterialTheme.typography.labelLarge,
        )
        Spacer(Modifier.height(YSpace.sm))
        DirectionOption(
            title = stringResource(R.string.reader_vertical),
            supporting = stringResource(R.string.reader_vertical_support),
            selected = settings.direction == ReadingDirection.Vertical,
            onClick = { onDirection(ReadingDirection.Vertical) },
        )
        DirectionOption(
            title = stringResource(R.string.reader_ltr),
            supporting = stringResource(R.string.reader_ltr_support),
            selected = settings.direction == ReadingDirection.LeftToRight,
            onClick = { onDirection(ReadingDirection.LeftToRight) },
        )
        DirectionOption(
            title = stringResource(R.string.reader_rtl),
            supporting = stringResource(R.string.reader_rtl_support),
            selected = settings.direction == ReadingDirection.RightToLeft,
            onClick = { onDirection(ReadingDirection.RightToLeft) },
        )

        Spacer(Modifier.height(YSpace.lg))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.reader_two_pages),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = stringResource(R.string.reader_two_pages_support),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = settings.twoPagesInLandscape,
                onCheckedChange = onTwoPages,
            )
        }

        Spacer(Modifier.height(YSpace.lg))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.reader_page_gap),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.reader_page_gap_value, settings.pageGapDp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = settings.pageGapDp.toFloat(),
            onValueChange = { onGap(it.roundToInt()) },
            valueRange = 0f..ReaderSettingsStore.MAX_PAGE_GAP_DP.toFloat(),
        )
        Text(
            text = stringResource(R.string.reader_between_vertical_pages),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(YSpace.lg))
        Text(
            text = stringResource(R.string.reader_background),
            style = MaterialTheme.typography.labelLarge,
        )
        Spacer(Modifier.height(YSpace.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(YSpace.lg)) {
            ReaderBackground.entries.forEach { tone ->
                BackgroundSwatch(
                    background = tone,
                    selected = settings.background == tone,
                    onClick = { onBackground(tone) },
                )
            }
        }
    }
}

@Composable
private fun DirectionOption(
    title: String,
    supporting: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(YRadius.control))
            .background(
                if (selected) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                } else {
                    Color.Transparent
                },
            )
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = YSpace.md, vertical = YSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            Text(
                text = supporting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = stringResource(R.string.reader_selected),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun BackgroundSwatch(
    background: ReaderBackground,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(YRadius.control))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(YSpace.xs),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(background.surface())
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = if (background == ReaderBackground.Paper) Color.Black else Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(Modifier.height(YSpace.xs))
        Text(text = background.label(), style = MaterialTheme.typography.labelSmall)
    }
}

private fun ReaderBackground.surface(): Color = when (this) {
    ReaderBackground.Black -> Color.Black
    ReaderBackground.Ink -> Color(0xFF0B0C0F)
    ReaderBackground.Paper -> Color(0xFFF4F1EA)
}

@Composable
private fun ReaderBackground.label(): String = stringResource(
    when (this) {
        ReaderBackground.Black -> R.string.reader_black
        ReaderBackground.Ink -> R.string.reader_ink
        ReaderBackground.Paper -> R.string.reader_paper
    },
)

/** Compose can be hosted inside a themed wrapper; find the Activity that owns it. */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
