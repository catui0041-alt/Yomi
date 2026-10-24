package app.yomi.ui.manga

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yomi.Graph
import app.yomi.data.ChapterEntity
import app.yomi.data.MangaEntity
import app.yomi.design.YCover
import app.yomi.design.YIconButton
import app.yomi.design.YRadius
import app.yomi.design.YSpace
import app.yomi.design.YSize
import app.yomi.design.YRule
import app.yomi.design.YTopBar
import kotlinx.coroutines.launch

/**
 * One title: cover, facts, and its chapter list.
 *
 * The primary action is not "open" but "continue": a manga reader is used to
 * resume reading, and making the user find their chapter again is the single most
 * common annoyance in the category.
 */
@Composable
fun MangaScreen(
    mangaId: Long,
    onOpenChapter: (String) -> Unit,
    onBack: () -> Unit,
) {
    var manga by remember { mutableStateOf<MangaEntity?>(null) }
    val chapters by Graph.library.observeChapters(mangaId).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var inLibrary by remember { mutableStateOf(false) }

    LaunchedEffect(mangaId) {
        manga = Graph.library.manga(mangaId)
        inLibrary = manga?.inLibrary == true
    }

    val firstUnread = chapters.firstOrNull { !it.read } ?: chapters.firstOrNull()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(bottom = YSpace.pageBottom),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            item {
                YTopBar(
                    title = manga?.title.orEmpty(),
                    subtitle = manga?.author,
                    leading = {
                        YIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            label = "Back",
                            onClick = onBack,
                        )
                    },
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = YSpace.gutter, vertical = YSpace.lg),
                ) {
                    YCover(
                        url = manga?.coverUrl,
                        contentDescription = manga?.title,
                        modifier = Modifier.width(YSize.coverWidth * 0.82f),
                    )
                    Spacer(Modifier.width(YSpace.lg))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = manga?.title.orEmpty(),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(YSpace.xs))
                        Text(
                            text = chapterSummary(chapters),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(YSpace.md))

                        Pill(
                            label = if (inLibrary) "In library" else "Add to library",
                            leading = {
                                if (inLibrary) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.LibraryAdd,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            },
                            onClick = {
                                val next = !inLibrary
                                inLibrary = next
                                scope.launch { Graph.library.setInLibrary(mangaId, next) }
                            },
                        )

                        if (firstUnread != null) {
                            Spacer(Modifier.height(YSpace.sm))
                            Pill(
                                label = if (firstUnread.read) "Read again" else "Continue — ${firstUnread.name}",
                                leading = {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                },
                                filled = true,
                                onClick = { onOpenChapter(firstUnread.url) },
                            )
                        }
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
                Text(
                    text = "Chapters",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(
                        start = YSpace.gutter,
                        end = YSpace.gutter,
                        top = YSpace.section,
                        bottom = YSpace.sm,
                    ),
                )
            }

            if (chapters.isEmpty()) {
                item {
                    Text(
                        text = "No chapters found in this folder.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = YSpace.gutter),
                    )
                }
            }

            items(chapters, key = { it.url }) { chapter ->
                ChapterRow(chapter = chapter, onClick = { onOpenChapter(chapter.url) })
            }
        }
    }
}

@Composable
private fun ChapterRow(chapter: ChapterEntity, onClick: () -> Unit) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = YSpace.gutter, vertical = YSpace.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = chapter.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = if (chapter.read) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                if (chapter.lastPageRead > 0 && !chapter.read) {
                    Text(
                        text = "Resume at page ${chapter.lastPageRead + 1}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (chapter.read) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Read",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        YRule(modifier = Modifier.padding(start = YSpace.gutter))
    }
}

/** A tonal action. Filled when it is the primary thing on the screen, flat otherwise. */
@Composable
private fun Pill(
    label: String,
    onClick: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
    filled: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(YRadius.pill)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(if (filled) scheme.primary.copy(alpha = 0.16f) else scheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = YSpace.lg, vertical = YSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(YSpace.sm),
    ) {
        leading?.invoke()
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (filled) scheme.primary else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun chapterSummary(chapters: List<ChapterEntity>): String = when {
    chapters.isEmpty() -> "No chapters"
    chapters.size == 1 -> "1 chapter · ${if (chapters.first().read) "read" else "unread"}"
    else -> "${chapters.size} chapters · ${chapters.count { !it.read }} unread"
}
