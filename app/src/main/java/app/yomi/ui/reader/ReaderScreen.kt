package app.yomi.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.ViewStream
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yomi.Graph
import app.yomi.data.ChapterEntity
import app.yomi.data.MangaEntity
import app.yomi.design.YIconButton
import app.yomi.design.YRadius
import app.yomi.design.YSpace
import app.yomi.source.SChapter
import app.yomi.source.SPage
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The reader.
 *
 * Two layouts, one source of truth: [vertical] chooses how pages are laid out, and
 * nothing else in the screen changes with it. Chrome hides on tap because a page of
 * art is the content — the controls are guests.
 *
 * Progress is written as the user moves, and a chapter is marked read only when the
 * last page is actually reached. Closing at page 3 of 40 must not claim completion.
 */
@Composable
fun ReaderScreen(
    mangaId: Long,
    chapterUrl: String,
    onBack: () -> Unit,
    onOpenChapter: (String) -> Unit = {},
) {
    var manga by remember { mutableStateOf<MangaEntity?>(null) }
    var chapter by remember { mutableStateOf<ChapterEntity?>(null) }
    var chapters by remember { mutableStateOf<List<ChapterEntity>>(emptyList()) }
    var pages by remember { mutableStateOf<List<SPage>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    var vertical by rememberSaveable { mutableStateOf(true) }
    var chrome by remember { mutableStateOf(true) }

    LaunchedEffect(mangaId, chapterUrl) {
        error = null
        pages = null
        chapter = null

        val title = Graph.library.manga(mangaId)
        if (title == null) {
            error = "This title is no longer in the library."
            return@LaunchedEffect
        }
        manga = title

        val list = Graph.library.chapters(mangaId)
        chapters = list
        val current = list.firstOrNull { it.url == chapterUrl }
        if (current == null) {
            error = "This chapter is no longer available."
            return@LaunchedEffect
        }
        chapter = current

        val source = Graph.sources().byId(title.sourceId)
        if (source == null) {
            error = "The source \"${title.sourceId}\" is not installed."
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
            error = it.message ?: "This chapter could not be opened."
            emptyList()
        }
    }

    val pageList = pages.orEmpty()
    val pagerState = rememberPagerState(pageCount = { pageList.size.coerceAtLeast(1) })
    val listState = rememberLazyListState()

    val position = if (vertical) listState.firstVisibleItemIndex else pagerState.currentPage

    // The title screen promises "resume at page 12"; opening at page 1 would break
    // that promise and then overwrite the saved position with 0.
    var restored by remember(chapterUrl) { mutableStateOf(false) }
    LaunchedEffect(pageList.size, chapter?.url) {
        val saved = chapter?.lastPageRead ?: return@LaunchedEffect
        if (pageList.isEmpty() || restored) return@LaunchedEffect
        val start = saved.coerceIn(0, pageList.lastIndex)
        if (vertical) listState.scrollToItem(start) else pagerState.scrollToPage(start)
        restored = true
    }

    LaunchedEffect(position, pageList.size, chapterUrl, restored) {
        if (pageList.isNotEmpty() && restored) {
            Graph.library.recordRead(
                mangaId = mangaId,
                chapterUrl = chapterUrl,
                page = position.coerceIn(0, pageList.lastIndex),
                total = pageList.size,
            )
        }
    }

    val nextChapter = chapter?.let { current ->
        val index = chapters.indexOfFirst { it.url == current.url }
        if (index >= 0) chapters.getOrNull(index + 1) else null
    }

    // Switching layout must keep the reader's place, otherwise the mode toggle
    // silently throws the user back to page one.
    val scope = rememberCoroutineScope()
    val toggleLayout = {
        if (vertical) {
            val target = pagerState.currentPage
            scope.launch { listState.scrollToItem(target) }
            vertical = false
        } else {
            val target = position
            scope.launch { pagerState.scrollToPage(target) }
            vertical = true
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        val contentModifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { chrome = !chrome } }

        when {
            error != null -> ReaderMessage(
                title = "Cannot open this chapter",
                body = error.orEmpty(),
                actionLabel = "Back to chapters",
                onAction = onBack,
            )

            pages == null -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }

            pageList.isEmpty() -> ReaderMessage(
                title = "No pages",
                body = "The source found no readable images in this chapter.",
                actionLabel = "Back to chapters",
                onAction = onBack,
            )

            vertical -> LazyColumn(state = listState, modifier = contentModifier) {
                items(pageList, key = { it.index }) { page ->
                    AsyncImage(
                        model = page.url,
                        contentDescription = "Page ${page.index + 1}",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (nextChapter != null) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(YSpace.xl)) {
                            ReaderButton(
                                label = "Next — ${nextChapter.name}",
                                onClick = { onOpenChapter(nextChapter.url) },
                            )
                        }
                    }
                }
            }

            else -> HorizontalPager(state = pagerState, modifier = contentModifier) { index ->
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    AsyncImage(
                        model = pageList.getOrNull(index)?.url,
                        contentDescription = "Page ${index + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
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
                YIconButton(icon = Icons.Rounded.Close, label = "Close", onClick = onBack, tint = Color.White)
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
                    icon = if (vertical) Icons.Rounded.ViewCarousel else Icons.Rounded.ViewStream,
                    label = if (vertical) "Horizontal reading" else "Vertical reading",
                    onClick = toggleLayout,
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
                    .padding(horizontal = YSpace.lg, vertical = YSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "${(position + 1).coerceAtMost(pageList.size)} / ${pageList.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.8f),
                )
                if (nextChapter != null) {
                    ReaderButton(
                        label = "Next chapter",
                        trailingIcon = true,
                        onClick = { onOpenChapter(nextChapter.url) },
                    )
                }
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
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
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
            )
            Spacer(Modifier.height(YSpace.lg))
            ReaderButton(label = actionLabel, onClick = onAction)
        }
    }
}

@Composable
private fun ReaderButton(
    label: String,
    onClick: () -> Unit,
    trailingIcon: Boolean = false,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(YRadius.pill))
            .background(Color.White.copy(alpha = 0.12f))
            .padding(horizontal = YSpace.lg, vertical = YSpace.sm)
            .clickable(onClick = onClick),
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
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(16.dp),
            )
            Text(text = label, style = MaterialTheme.typography.labelLarge, color = Color.White)
        }
    }
}
