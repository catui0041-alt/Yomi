package app.yomi.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.yomi.design.YBottomBar
import app.yomi.design.YNavItem
import app.yomi.design.YSpace
import app.yomi.ui.browse.BrowseScreen
import app.yomi.ui.history.HistoryScreen
import app.yomi.ui.library.LibraryScreen
import app.yomi.ui.manga.MangaScreen
import app.yomi.ui.more.MoreScreen
import app.yomi.ui.reader.ReaderScreen

/**
 * The whole navigation of the app, in one function.
 *
 * Depth is capped at three (tab → title → reader) because a reader has no use for
 * a stack: everything else lives inside a screen. The three pieces of state below
 * are primitives on purpose, so process death restores them without a custom Saver.
 */
@Composable
fun YomiRoot() {
    var tab by rememberSaveable { mutableStateOf(0) }
    var mangaId by rememberSaveable { mutableStateOf<Long?>(null) }
    var chapterUrl by rememberSaveable { mutableStateOf<String?>(null) }

    val openManga = { id: Long -> mangaId = id }
    val openChapter = { url: String -> chapterUrl = url }
    val closeReader = { chapterUrl = null }
    val closeManga = {
        chapterUrl = null
        mangaId = null
    }

    BackHandler(enabled = mangaId != null) { closeManga() }

    Box(modifier = Modifier.fillMaxSize()) {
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
                        0 -> LibraryScreen(onOpen = openManga)
                        1 -> BrowseScreen(onOpen = openManga)
                        2 -> HistoryScreen(onOpen = openManga)
                        else -> MoreScreen()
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

private val DESTINATIONS = listOf(
    YNavItem("Library", Icons.Outlined.Collections),
    YNavItem("Browse", Icons.Outlined.Explore),
    YNavItem("History", Icons.Outlined.History),
    YNavItem("More", Icons.Outlined.Tune),
)
