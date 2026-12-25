package app.yomi.ui.updates

import android.text.format.DateUtils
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
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yomi.Graph
import app.yomi.R
import app.yomi.data.MangaEntity
import app.yomi.data.UnreadChapter
import app.yomi.design.YBadge
import app.yomi.design.YEmptyState
import app.yomi.design.YIconButton
import app.yomi.design.YRule
import app.yomi.design.YSpace
import app.yomi.design.YTopBar
import app.yomi.ui.common.sourceLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A title with at least one unread chapter that carries a date. */
data class UpdateGroup(
    val manga: MangaEntity,
    /** Newest chapters shown for the title; capped so one title cannot fill the page. */
    val chapters: List<UnreadChapter>,
    val unreadCount: Int,
    val newCount: Int,
    val hasNew: Boolean,
)

private const val CHAPTERS_PER_TITLE = 5

/**
 * Groups unread dated chapters by title, newest first.
 *
 * A title that was never opened has seenAt = 0 and gets no "new" badge: the
 * badge means "changed since your last visit", not "unread", the same rule the
 * shelf uses. Fresh chapters are still listed, just without the accent.
 */
fun buildUpdateGroups(
    items: List<UnreadChapter>,
    seen: Map<Long, Long>,
): List<UpdateGroup> =
    items.groupBy { it.manga.id }.values.map { list ->
        val manga = list.first().manga
        val stamp = seen[manga.id] ?: 0L
        val fresh = if (stamp > 0L) list.count { it.uploadedAt > stamp } else 0
        UpdateGroup(
            manga = manga,
            chapters = list.sortedByDescending { it.uploadedAt }.take(CHAPTERS_PER_TITLE),
            unreadCount = list.size,
            newCount = fresh,
            hasNew = fresh > 0,
        )
    }.sortedWith(
        compareByDescending<UpdateGroup> { it.chapters.firstOrNull()?.uploadedAt ?: 0L }
            .thenBy { it.manga.title.lowercase() },
    )

/**
 * New chapters across the library, grouped by title, with a manual check for
 * one title or all of them. Only unread chapters with a real upload date are
 * listed; local shelves that report no dates stay quiet instead of pretending.
 */
@Composable
fun UpdatesScreen(
    onOpen: (Long) -> Unit,
    onResume: (Long, String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val unreadFlow by Graph.library.observeUnreadChapters().collectAsState(initial = null)
    val seen by Graph.chapterNews.seen.collectAsState()
    val library by Graph.library.observeLibrary().collectAsState(initial = null)
    val titles = library.orEmpty()
    val groups = remember(unreadFlow, seen) {
        buildUpdateGroups(unreadFlow.orEmpty(), seen)
    }

    var checking by remember { mutableStateOf(false) }
    var checkingTitleId by remember { mutableStateOf<Long?>(null) }
    var status by remember { mutableStateOf<String?>(null) }

    fun summary(done: Int, arrived: Int, failed: Int): String {
        val titlesText = context.resources.getQuantityString(R.plurals.title_count, done, done)
        val newText = if (arrived == 0) {
            context.getString(R.string.manga_refresh_none)
        } else {
            context.resources.getQuantityString(R.plurals.manga_refresh_new, arrived, arrived)
        }
        return if (failed == 0) {
            context.getString(R.string.library_check_done, titlesText, newText)
        } else {
            val failedText = context.resources.getQuantityString(R.plurals.failure_count, failed, failed)
            context.getString(R.string.library_check_done_failed, titlesText, newText, failedText)
        }
    }

    fun checkTitle(title: MangaEntity) {
        if (checking || checkingTitleId != null) return
        scope.launch {
            checkingTitleId = title.id
            status = null
            try {
                val arrived = withContext(Dispatchers.IO) { Graph.updater.check(title) }
                val newText = if (arrived == 0) {
                    context.getString(R.string.manga_refresh_none)
                } else {
                    context.resources.getQuantityString(R.plurals.manga_refresh_new, arrived, arrived)
                }
                status = context.getString(R.string.library_check_done, title.title, newText)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                val failedText = context.resources.getQuantityString(R.plurals.failure_count, 1, 1)
                status = context.getString(
                    R.string.library_check_done_failed,
                    title.title,
                    context.getString(R.string.manga_refresh_none),
                    failedText,
                )
            } finally {
                checkingTitleId = null
            }
        }
    }

    fun checkAll() {
        if (checking || titles.isEmpty()) return
        scope.launch {
            checking = true
            status = null
            val total = titles.size
            var done = 0
            var arrived = 0
            var failed = 0
            for (title in titles) {
                status = context.getString(R.string.library_check_running, done + 1, total)
                try {
                    arrived += withContext(Dispatchers.IO) { Graph.updater.check(title) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    failed++
                }
                done++
            }
            status = summary(done, arrived, failed)
            checking = false
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = YSpace.pageBottom),
        modifier = Modifier
            .fillMaxSize()
            .testTag("updates")
            .statusBarsPadding(),
    ) {
        item {
            YTopBar(
                title = stringResource(R.string.updates_title),
                subtitle = when {
                    unreadFlow == null -> stringResource(R.string.updates_subtitle_loading)
                    groups.isEmpty() -> stringResource(R.string.updates_subtitle_none)
                    else -> {
                        val titlesText = pluralStringResource(
                            R.plurals.title_count,
                            groups.size,
                            groups.size,
                        )
                        val chaptersText = pluralStringResource(
                            R.plurals.chapter_count,
                            groups.sumOf { it.unreadCount },
                            groups.sumOf { it.unreadCount },
                        )
                        stringResource(R.string.updates_subtitle_count, titlesText, chaptersText)
                    }
                },
                actions = {
                    YIconButton(
                        icon = Icons.Rounded.Refresh,
                        label = stringResource(R.string.updates_check_all),
                        enabled = !checking && titles.isNotEmpty(),
                        onClick = { checkAll() },
                    )
                },
            )
        }

        if (status != null) {
            item {
                Text(
                    text = status.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = YSpace.gutter, vertical = YSpace.sm),
                )
            }
        }

        when {
            unreadFlow == null -> item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(YSpace.xxl),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }

            groups.isEmpty() -> item {
                val canCheck = titles.isNotEmpty()
                val checkAction: (() -> Unit)? = if (canCheck) {
                    { checkAll() }
                } else {
                    null
                }
                YEmptyState(
                    title = stringResource(R.string.updates_empty_title),
                    body = stringResource(R.string.updates_empty_body),
                    modifier = Modifier.padding(horizontal = YSpace.gutter),
                    actionLabel = if (canCheck) {
                        stringResource(R.string.updates_check_all)
                    } else {
                        null
                    },
                    onAction = checkAction,
                )
            }

            else -> groups.forEach { group ->
                item(key = "group-${group.manga.id}") {
                    UpdateHeader(
                        group = group,
                        checking = checking || checkingTitleId != null,
                        onOpen = { onOpen(group.manga.id) },
                        onCheck = { checkTitle(group.manga) },
                    )
                }
                items(
                    items = group.chapters,
                    key = { chapter -> "chapter-${group.manga.id}-${chapter.chapterUrl}" },
                ) { chapter ->
                    UpdateRow(
                        chapter = chapter,
                        onClick = { onResume(group.manga.id, chapter.chapterUrl) },
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateHeader(
    group: UpdateGroup,
    checking: Boolean,
    onOpen: () -> Unit,
    onCheck: () -> Unit,
) {
    val extensionRevision by Graph.extensionRevision.collectAsState()
    val sources = remember(extensionRevision) { Graph.sources().all() }
    val source = sourceLabel(
        sourceId = group.manga.sourceId,
        fallback = sources.firstOrNull { it.id == group.manga.sourceId }?.name ?: group.manga.sourceId,
    )
    val chaptersText = pluralStringResource(
        R.plurals.chapter_count,
        group.unreadCount,
        group.unreadCount,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = YSpace.gutter, end = YSpace.sm, top = YSpace.lg, bottom = YSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onOpen),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = group.manga.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (group.hasNew) {
                    Spacer(Modifier.width(YSpace.sm))
                    YBadge(text = stringResource(R.string.library_new_badge), accent = true)
                }
            }
            Text(
                text = stringResource(R.string.updates_subtitle_count, source, chaptersText),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        YIconButton(
            icon = Icons.Rounded.Refresh,
            label = stringResource(R.string.updates_check_title),
            enabled = !checking,
            onClick = onCheck,
        )
    }
    YRule(modifier = Modifier.padding(start = YSpace.gutter))
}

@Composable
private fun UpdateRow(
    chapter: UnreadChapter,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = YSpace.gutter, vertical = YSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = chapter.chapterName,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(
                    R.string.updates_uploaded,
                    DateUtils.getRelativeTimeSpanString(
                        chapter.uploadedAt,
                        System.currentTimeMillis(),
                        DateUtils.MINUTE_IN_MILLIS,
                    ).toString(),
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = stringResource(R.string.library_continue),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
    }
}
