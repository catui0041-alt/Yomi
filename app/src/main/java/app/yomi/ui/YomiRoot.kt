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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.yomi.Graph
import app.yomi.design.YBottomBar
import app.yomi.design.YNavItem
import app.yomi.design.YSpace
import app.yomi.design.YomiSplash
import app.yomi.design.splashHold
import app.yomi.ui.browse.BrowseScreen
import app.yomi.ui.history.HistoryScreen
import app.yomi.ui.library.LibraryScreen
import app.yomi.ui.manga.MangaScreen
import app.yomi.ui.more.MoreScreen
import app.yomi.ui.reader.ReaderScreen
import app.yomi.ui.welcome.WelcomeScreen

/**
 * The whole navigation of the app, in one function.
 *
 * Depth is capped at three (tab → title → reader) because a reader has no use for
 * a stack: everything else lives inside a screen. The three pieces of state below
 * are primitives on purpose, so process death restores them without a custom Saver.
 *
 * The welcome screen is not a destination in that stack. It is a first-run state
 * that sits before it, and its "open the guide" action is allowed to land straight
 * in the reader: the fastest honest proof that the app works is a readable page.
 */
@Composable
fun YomiRoot() {
    var tab by rememberSaveable { mutableStateOf(0) }
    var mangaId by rememberSaveable { mutableStateOf<Long?>(null) }
    var chapterUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var welcome by rememberSaveable { mutableStateOf(!Graph.onboarding().isComplete()) }
    var splash by rememberSaveable { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        splashHold()
        splash = false
    }

    BackHandler(enabled = welcome && !splash) {
        Graph.onboarding().complete()
        welcome = false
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

    BackHandler(enabled = !welcome && mangaId != null) {
        if (chapterUrl != null) {
            chapterUrl = null
        } else {
            mangaId = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (!splash) {
            if (welcome) {
                WelcomeScreen(
                    onDone = { welcome = false },
                    onOpenGuide = { id, url ->
                        Graph.onboarding().complete()
                        welcome = false
                        tab = 0
                        resume(id, url)
                    },
                )
            } else {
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

                    else -> {
                        Box(modifier = Modifier.fillMaxSize()) {
                            when (tab) {
                                0 -> LibraryScreen(
                                    onOpen = openManga,
                                    onResume = resume,
                                    onOpenGuide = { id, url ->
                                        welcome = false
                                        tab = 0
                                        resume(id, url)
                                    },
                                    onChooseWelcome = {
                                        Graph.onboarding().reset()
                                        welcome = true
                                    },
                                )

                                1 -> BrowseScreen(
                                    onOpen = openManga,
                                    onOpenGuide = { id, url ->
                                        welcome = false
                                        tab = 0
                                        resume(id, url)
                                    },
                                )

                                2 -> HistoryScreen(onOpen = openManga, onResume = resume)
                                else -> MoreScreen(
                                    onReplayWelcome = {
                                        Graph.onboarding().reset()
                                        welcome = true
                                    },
                                    onOpenGuide = { id, url ->
                                        welcome = false
                                        tab = 0
                                        resume(id, url)
                                    },
                                )
                            }

                            YBottomBar(
                                items = DESTINATIONS,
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
        }

        AnimatedVisibility(
            visible = splash,
            exit = fadeOut(tween(340)),
        ) {
            YomiSplash()
        }
    }
}

private val DESTINATIONS = listOf(
    YNavItem("Library", Icons.Outlined.Collections),
    YNavItem("Browse", Icons.Outlined.Explore),
    YNavItem("History", Icons.Outlined.History),
    YNavItem("More", Icons.Outlined.Tune),
)
