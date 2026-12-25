package app.yomi.ui.browse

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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yomi.Graph
import app.yomi.R
import app.yomi.data.ShelfImporter
import app.yomi.design.YActionButton
import app.yomi.design.YActionStyle
import app.yomi.design.YBadge
import app.yomi.design.YEmptyState
import app.yomi.design.YIconButton
import app.yomi.design.YMark
import app.yomi.design.YRadius
import app.yomi.design.YSpace
import app.yomi.design.YTopBar
import app.yomi.design.YomiTheme
import app.yomi.source.SManga
import app.yomi.source.mangaId
import app.yomi.source.mihon.MihonSource
import app.yomi.ui.common.openGuide
import app.yomi.ui.common.sourceBadge
import app.yomi.ui.common.sourceLabel
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A discovery surface that tells the truth about what exists today: the built-in
 * guide, the device shelf, and one honest card about remote sources still being
 * gated. No fake store, no disabled buttons pretending to be features.
 */
@Composable
fun BrowseScreen(
    onOpen: (Long) -> Unit,
    onOpenGuide: (Long, String) -> Unit,
    onOpenSource: (String) -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenSearch: () -> Unit,
) {
    val libraryIds by Graph.library.observeLibrary().collectAsState(initial = emptyList())
    val owned = remember(libraryIds) { libraryIds.map { it.id }.toSet() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val importer = remember { ShelfImporter(Graph.local(), Graph.library) }

    var titles by remember { mutableStateOf<List<SManga>?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    var opening by remember { mutableStateOf<String?>(null) }
    var guideBusy by remember { mutableStateOf(false) }

    suspend fun load() {
        failure = null
        titles = runCatching { withContext(Dispatchers.IO) { Graph.local().popular() } }
            .getOrElse {
                failure = context.getString(
                    R.string.browse_load_failed,
                    it.message ?: context.getString(R.string.error_unknown),
                )
                emptyList()
            }
    }

    LaunchedEffect(Unit) { load() }

    fun startGuide() {
        if (guideBusy) return
        scope.launch {
            guideBusy = true
            failure = null
            runCatching { openGuide() }
                .onSuccess { onOpenGuide(it.mangaId, it.chapterUrl) }
                .onFailure {
                    failure = context.getString(
                        R.string.browse_guide_failed,
                        it.message ?: context.getString(R.string.error_unknown),
                    )
                }
            guideBusy = false
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = YSpace.pageBottom),
        verticalArrangement = Arrangement.spacedBy(0.dp),
        modifier = Modifier
            .fillMaxSize()
            .testTag("browse")
            .statusBarsPadding(),
    ) {
        item {
            YTopBar(
                title = stringResource(R.string.browse_title),
                subtitle = when {
                    titles == null -> stringResource(R.string.browse_subtitle_loading)
                    titles.orEmpty().isEmpty() -> stringResource(R.string.browse_subtitle_guide_and_local)
                    else -> pluralStringResource(
                        R.plurals.device_title_count,
                        titles.orEmpty().size,
                        titles.orEmpty().size,
                    )
                },
                actions = {
                    YIconButton(
                        icon = Icons.Rounded.Search,
                        label = stringResource(R.string.global_search_open),
                        onClick = onOpenSearch,
                    )
                    YIconButton(
                        icon = Icons.Rounded.Refresh,
                        label = stringResource(R.string.browse_reload_shelf),
                        onClick = { scope.launch { load() } },
                    )
                },
            )
        }

        item {
            YomiTheme(darkTheme = true) {
                GuideHero(busy = guideBusy, onStart = { startGuide() })
            }
        }

        item {
            SectionTitle(
                title = stringResource(R.string.browse_on_device),
                supporting = stringResource(R.string.browse_on_device_supporting),
            )
        }

        when {
            titles == null -> item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(YSpace.xxl),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }

            failure != null -> item {
                YEmptyState(
                    title = stringResource(R.string.browse_unreadable),
                    body = failure.orEmpty(),
                    modifier = Modifier.padding(horizontal = YSpace.gutter),
                    actionLabel = stringResource(R.string.action_retry),
                    onAction = { scope.launch { load() } },
                )
            }

            titles.orEmpty().isEmpty() -> item {
                YEmptyState(
                    title = stringResource(R.string.browse_no_files),
                    body = stringResource(R.string.browse_no_files_body, Graph.local().shelfPath()),
                    modifier = Modifier.padding(horizontal = YSpace.gutter),
                    actionLabel = stringResource(R.string.action_reload),
                    onAction = { scope.launch { load() } },
                )
            }

            else -> items(titles.orEmpty(), key = { it.url }) { manga ->
                val busy = opening == manga.url
                ShelfRow(
                    manga = manga,
                    inLibrary = owned.contains(mangaId(Graph.local().id, manga.url)),
                    busy = busy,
                    onClick = {
                        if (!busy) {
                            scope.launch {
                                opening = manga.url
                                val result = runCatching {
                                    withContext(Dispatchers.IO) {
                                        importer.save(manga, inLibrary = false)
                                    }
                                }
                                opening = null
                                result.getOrNull()?.let { (id, _) -> onOpen(id) }
                                    ?: run {
                                        failure = context.getString(
                                            R.string.browse_open_failed,
                                            manga.title,
                                        )
                                    }
                            }
                        }
                    },
                )
            }
        }

        item {
            SectionTitle(
                title = stringResource(R.string.browse_sources),
                supporting = stringResource(R.string.browse_sources_supporting),
            )
            SourceList(
                onOpenSource = onOpenSource,
                onOpenExtensions = onOpenExtensions,
            )
        }
    }
}

@Composable
private fun GuideHero(busy: Boolean, onStart: () -> Unit) {
    val shape = RoundedCornerShape(YRadius.sheet)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = YSpace.gutter, vertical = YSpace.lg)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(0xFF3A1A0C),
                        Color(0xFF21131A),
                        Color(0xFF12141A),
                    ),
                ),
            ),
    ) {
        Column(modifier = Modifier.padding(YSpace.xl)) {
            YBadge(text = stringResource(R.string.browse_guide_badge), accent = true)
            Spacer(Modifier.height(YSpace.md))
            Text(
                text = stringResource(R.string.browse_guide_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFF4F5F7),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                YMark(modifier = Modifier.size(30.dp))
                Spacer(Modifier.width(YSpace.sm))
                Text(
                    text = stringResource(R.string.source_guide),
                    style = MaterialTheme.typography.titleSmall,
                    color = Color(0xFFFFD9C7),
                )
            }
            Spacer(Modifier.height(YSpace.sm))
            Text(
                text = stringResource(R.string.browse_guide_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFD6C4BD),
            )
            Spacer(Modifier.height(YSpace.lg))
            YActionButton(
                label = stringResource(
                    if (busy) R.string.browse_preparing else R.string.browse_read_guide,
                ),
                onClick = onStart,
                icon = Icons.Rounded.AutoStories,
                style = YActionStyle.Primary,
                enabled = !busy,
                loading = busy,
            )
        }
    }
}

@Composable
private fun SourceList(
    onOpenSource: (String) -> Unit,
    onOpenExtensions: () -> Unit,
) {
    val extensionRevision by Graph.extensionRevision.collectAsState()
    val sources = remember(extensionRevision) { Graph.sources().all() }
    val remote = sources.filter { MihonSource.isMihon(it.id) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = YSpace.gutter),
    ) {
        sources.filterNot { MihonSource.isMihon(it.id) }.forEach { source ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = YSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(YRadius.control))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoStories,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(YSpace.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = sourceLabel(source.id, source.name),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        text = stringResource(R.string.more_installed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                YBadge(text = sourceBadge(source.id), accent = true)
            }
        }

        remote.forEach { source ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(YRadius.control))
                    .clickable { onOpenSource(source.id) }
                    .padding(vertical = YSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(YRadius.control))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Language,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(YSpace.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = source.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = source.language.uppercase(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        if (remote.isEmpty()) {
            Text(
                text = stringResource(R.string.browse_no_extensions),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(YRadius.control))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(onClick = onOpenExtensions)
                    .padding(YSpace.md),
            )
        }
        Spacer(Modifier.height(YSpace.xl))
    }
}

@Composable
private fun SectionTitle(title: String, supporting: String?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = YSpace.gutter, vertical = YSpace.sm),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        if (supporting != null) {
            Text(
                text = supporting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ShelfRow(
    manga: SManga,
    inLibrary: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !busy, onClick = onClick)
            .padding(horizontal = YSpace.gutter, vertical = YSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = manga.coverUrl,
            contentDescription = null,
            placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
            error = ColorPainter(MaterialTheme.colorScheme.surfaceVariant),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(width = 56.dp, height = 76.dp)
                .clip(RoundedCornerShape(YRadius.control))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.width(YSpace.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = manga.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = when {
                    busy -> stringResource(R.string.browse_opening)
                    inLibrary -> stringResource(R.string.browse_in_library)
                    else -> stringResource(R.string.browse_on_shelf)
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (inLibrary) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
