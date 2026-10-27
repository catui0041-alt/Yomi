package app.yomi.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.yomi.R
import app.yomi.design.YBottomBar
import app.yomi.design.YNavItem
import app.yomi.design.YSpace
import app.yomi.design.YomiSplash
import app.yomi.design.splashHold
import app.yomi.ui.browse.BrowseScreen
import app.yomi.ui.downloads.DownloadsScreen
import app.yomi.ui.history.HistoryScreen
import app.yomi.ui.library.LibraryScreen
import app.yomi.ui.manga.MangaScreen
import app.yomi.ui.more.MoreScreen
import app.yomi.ui.reader.ReaderScreen
import app.yomi.ui.search.GlobalSearchScreen
import app.yomi.ui.source.SourceScreen

/**
 * The whole navigation of the app, in one function.
 *
 * Depth is capped at three (tab → title → reader) because a reader has no use for
 * a stack: everything else lives inside a screen. The three pieces of state below
 * are primitives on purpose, so process death restores them without a custom Saver.
 *
 * The library is the first real screen. There is no welcome gate: a new install
 * lands on the shelf, where the empty state itself offers the local folder, the
 * backup restore and the optional guide. The guide remains a normal title, so it
 * can be opened later without blocking the library.
 */
@Composable
fun YomiRoot(darkTheme: Boolean, onSystemBarTheme: (Boolean) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var mangaId by rememberSaveable { mutableStateOf<Long?>(null) }
    var chapterUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var sourceId by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var showDownloads by rememberSaveable { mutableStateOf(false) }
    // Carried into GlobalSearchScreen so "search every source" opens on the
    // query the reader already typed, instead of an empty field.
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var splash by rememberSaveable { mutableStateOf(true) }

    // Reader controls and the splash are always dark, even in a light app theme.
    // Derive bar contrast from navigation so leaving the reader restores it too.
    SideEffect { onSystemBarTheme(darkTheme || splash || chapterUrl != null) }

    LaunchedEffect(Unit) {
        splashHold()
        splash = false
    }

    val openManga = { id: Long ->
        chapterUrl = null
        mangaId = id
    }
    val openChapter = { url: String -> chapterUrl = url }
    val resume = { id: Long, url: String ->
        mangaId = id
        chapterUrl = url
    }
    val closeReader = { chapterUrl = null }
    val closeManga = {
        chapterUrl = null
        mangaId = null
    }

    BackHandler(enabled = mangaId != null || sourceId != null || searching || showDownloads) {
        when {
            chapterUrl != null -> chapterUrl = null
            mangaId != null -> mangaId = null
            sourceId != null -> sourceId = null
            searching -> searching = false
            else -> showDownloads = false
        }
    }

    val destinations = listOf(
        YNavItem(stringResource(R.string.tab_library), Icons.Outlined.Collections),
        YNavItem(stringResource(R.string.tab_browse), Icons.Outlined.Explore),
        YNavItem(stringResource(R.string.tab_history), Icons.Outlined.History),
        YNavItem(stringResource(R.string.tab_more), Icons.Outlined.Tune),
    )

    Box(modifier = Modifier.fillMaxSize()) {
        if (!splash) {
            when {
                mangaId != null && chapterUrl != null -> ReaderScreen(
                    mangaId = mangaId!!,
                    chapterUrl = chapterUrl!!,
                    onBack = closeReader,
                    onOpenChapter = openChapter,
                )

                mangaId != null -> MangaScreen(
                    mangaId = mangaId!!,
                    onOpenChapter = openChapter,
                    onBack = closeManga,
                )

                sourceId != null -> SourceScreen(
                    sourceId = sourceId!!,
                    onOpen = openManga,
                    onBack = { sourceId = null },
                )

                showDownloads -> DownloadsScreen(onBack = { showDownloads = false })

                searching -> GlobalSearchScreen(
                    initialQuery = searchQuery,
                    onOpen = openManga,
                    onBack = { searching = false },
                )

                else -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        when (tab) {
                            0 -> LibraryScreen(
                                onOpen = openManga,
                                onResume = resume,
                                onOpenGuide = { id, url ->
                                    tab = 0
                                    resume(id, url)
                                },
                                onBrowse = { tab = 1 },
                                onSearchSources = { query ->
                                    searchQuery = query
                                    searching = true
                                },
                            )

                            1 -> BrowseScreen(
                                onOpen = openManga,
                                onOpenGuide = { id, url ->
                                    tab = 0
                                    resume(id, url)
                                },
                                onOpenSource = {
                                    searching = false
                                    sourceId = it
                                },
                                onOpenExtensions = { tab = 3 },
                                onOpenSearch = {
                                    searchQuery = ""
                                    searching = true
                                },
                            )

                            2 -> HistoryScreen(onOpen = openManga, onResume = resume)
                            else -> MoreScreen(
                                onOpenGuide = { id, url ->
                                    tab = 0
                                    resume(id, url)
                                },
                                onOpenDownloads = { showDownloads = true },
                            )
                        }

                        YBottomBar(
                            items = destinations,
                            selected = tab,
                            onSelect = { tab = it },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = YSpace.xs),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = splash,
            exit = fadeOut(tween(340)),
        ) {
            YomiSplash()
        }
    }
}
