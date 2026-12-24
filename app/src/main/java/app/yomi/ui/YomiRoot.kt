package app.yomi.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NewReleases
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import app.yomi.R
import app.yomi.design.LocalMotionScale
import app.yomi.design.YBottomBar
import app.yomi.design.YMotion
import app.yomi.design.YNavItem
import app.yomi.design.YSpace
import app.yomi.design.YomiSplash
import app.yomi.design.splashHold
import app.yomi.design.yMillis
import app.yomi.ui.browse.BrowseScreen
import app.yomi.ui.downloads.DownloadsScreen
import app.yomi.ui.history.HistoryScreen
import app.yomi.ui.library.LibraryScreen
import app.yomi.ui.manga.MangaScreen
import app.yomi.ui.more.MoreScreen
import app.yomi.ui.reader.ReaderScreen
import app.yomi.ui.search.GlobalSearchScreen
import app.yomi.ui.source.SourceScreen
import app.yomi.ui.updates.UpdatesScreen

/**
 * Where the app is right now, as one value.
 *
 * Five booleans decided which screen to show; a transition has nothing to diff
 * in five booleans. One destination carries the data the pushed screen needs, so
 * the outgoing screen keeps rendering *its* title while the incoming one rises —
 * instead of both briefly showing the same arguments.
 */
private sealed interface Destination {
    data class Tab(val index: Int) : Destination
    data class Title(val mangaId: Long) : Destination
    data class Source(val sourceId: String) : Destination
    object Downloads : Destination
    object Search : Destination
    object History : Destination
    data class Reader(val mangaId: Long, val chapterUrl: String) : Destination
}

/** Tab → title → reader. Depth is the only thing the transition needs to know. */
private val Destination.depth: Int
    get() = when (this) {
        is Destination.Tab -> 1
        is Destination.Title -> 2
        is Destination.Source -> 2
        Destination.Downloads -> 2
        Destination.Search -> 2
        Destination.History -> 2
        is Destination.Reader -> 3
    }

/**
 * The whole navigation of the app, in one function.
 *
 * Depth is capped at three (tab → title → reader) because a reader has no use for
 * a stack: everything else lives inside a screen. The state below stays
 * primitives on purpose, so process death restores it without a custom Saver.
 *
 * The library is the first real screen. There is no welcome gate: a new install
 * lands on the shelf, where the empty state itself offers the local folder, the
 * backup restore and the optional guide. The guide remains a normal title, so it
 * can be opened later without blocking the library.
 *
 * Motion follows docs/UI_MOTION_SPEC.md: a pushed screen rises 8dp while the one
 * below fades, a tab switch only cross-fades (nothing was pushed), and the bottom
 * bar lives outside the transition so switching tabs never blinks it.
 */
@Composable
fun YomiRoot(darkTheme: Boolean, onSystemBarTheme: (Boolean) -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var mangaId by rememberSaveable { mutableStateOf<Long?>(null) }
    var chapterUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var sourceId by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var showDownloads by rememberSaveable { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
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

    BackHandler(
        enabled = mangaId != null || sourceId != null || searching || showDownloads || showHistory,
    ) {
        when {
            chapterUrl != null -> chapterUrl = null
            mangaId != null -> mangaId = null
            sourceId != null -> sourceId = null
            searching -> searching = false
            showDownloads -> showDownloads = false
            else -> showHistory = false
        }
    }

    val destinations = listOf(
        YNavItem(stringResource(R.string.tab_library), Icons.Outlined.Collections),
        YNavItem(stringResource(R.string.tab_browse), Icons.Outlined.Explore),
        YNavItem(stringResource(R.string.tab_updates), Icons.Outlined.NewReleases),
        YNavItem(stringResource(R.string.tab_more), Icons.Outlined.Tune),
    )

    // Durations are read here, before the transition, so the spec lambda stays a
    // pure function of the two destinations.
    val enterMs = yMillis(YMotion.standard)
    val exitMs = yMillis(YMotion.quick)
    val enterOffset = with(LocalDensity.current) {
        if (LocalMotionScale.current <= 0f) 0 else YSpace.enterOffset.roundToPx()
    }

    val destination: Destination = when {
        mangaId != null && chapterUrl != null -> Destination.Reader(mangaId!!, chapterUrl!!)
        mangaId != null -> Destination.Title(mangaId!!)
        sourceId != null -> Destination.Source(sourceId!!)
        showDownloads -> Destination.Downloads
        searching -> Destination.Search
        showHistory -> Destination.History
        else -> Destination.Tab(tab)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = destination,
            transitionSpec = {
                // Deeper means pushed: the new screen rises a little into place.
                // Shallower means popped: it comes straight back, and the one
                // being left slides out. Same depth (a tab switch) only fades.
                when {
                    targetState.depth > initialState.depth ->
                        (fadeIn(tween(enterMs)) + slideInVertically(tween(enterMs)) { enterOffset }) togetherWith
                            fadeOut(tween(exitMs))

                    targetState.depth < initialState.depth ->
                        fadeIn(tween(exitMs)) togetherWith
                            (fadeOut(tween(enterMs)) +
                                slideOutVertically(tween(enterMs)) { enterOffset })

                    else -> fadeIn(tween(enterMs)) togetherWith fadeOut(tween(enterMs))
                }
            },
            label = "yomi-screen",
        ) { target ->
            when (target) {
                is Destination.Reader -> ReaderScreen(
                    mangaId = target.mangaId,
                    chapterUrl = target.chapterUrl,
                    onBack = closeReader,
                    onOpenChapter = openChapter,
                )

                is Destination.Title -> MangaScreen(
                    mangaId = target.mangaId,
                    onOpenChapter = openChapter,
                    onBack = closeManga,
                )

                is Destination.Source -> SourceScreen(
                    sourceId = target.sourceId,
                    onOpen = openManga,
                    onBack = { sourceId = null },
                )

                Destination.Downloads -> DownloadsScreen(onBack = { showDownloads = false })

                Destination.Search -> GlobalSearchScreen(
                    initialQuery = searchQuery,
                    onOpen = openManga,
                    onBack = { searching = false },
                )

                Destination.History -> HistoryScreen(
                    onOpen = openManga,
                    onResume = resume,
                )

                is Destination.Tab -> when (target.index) {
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

                    2 -> UpdatesScreen(onOpen = openManga, onResume = resume)
                    else -> MoreScreen(
                        onOpenGuide = { id, url ->
                            tab = 0
                            resume(id, url)
                        },
                        onOpenDownloads = { showDownloads = true },
                        onOpenHistory = { showHistory = true },
                    )
                }
            }
        }

        // Outside the transition on purpose: a tab change must not fade the bar
        // out and back in while the indicator is already animating across it.
        AnimatedVisibility(
            visible = destination is Destination.Tab,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(exitMs)),
            exit = fadeOut(tween(exitMs)),
        ) {
            YBottomBar(
                items = destinations,
                selected = tab,
                onSelect = { tab = it },
            )
        }

        AnimatedVisibility(
            visible = splash,
            exit = fadeOut(tween(yMillis(YMotion.deliberate))),
        ) {
            YomiSplash()
        }
    }
}
