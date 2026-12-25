package app.yomi.ui.source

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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yomi.Graph
import app.yomi.R
import app.yomi.data.ShelfImporter
import app.yomi.design.YBadge
import app.yomi.design.YEmptyState
import app.yomi.design.YIconButton
import app.yomi.design.YSpace
import app.yomi.design.YTopBar
import app.yomi.source.SManga
import app.yomi.source.SourceFeed
import app.yomi.source.listing
import app.yomi.source.mangaId
import app.yomi.ui.common.sourceLabel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import app.yomi.source.mihon.RemoteImageHeaders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One installed source, browsed directly.
 *
 * Popular titles arrive one catalogue page at a time; a text search starts a
 * fresh feed and keeps the query across rotation. Tapping a title imports it
 * into the library through the same importer the local shelf uses, so the
 * reader, progress and backup paths never special-case a remote source.
 */
@Composable
fun SourceScreen(
    sourceId: String,
    onOpen: (Long) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val extensionRevision by Graph.extensionRevision.collectAsState()
    val sources = remember(extensionRevision) { Graph.sources().all() }
    val source = remember(sourceId, sources) { sources.firstOrNull { it.id == sourceId } }
    val libraryIds by Graph.library.observeLibrary().collectAsState(initial = emptyList())
    val owned = remember(libraryIds) { libraryIds.map { it.id }.toSet() }

    var feed by remember(sourceId) { mutableStateOf<SourceFeed?>(null) }
    var failure by remember(sourceId) { mutableStateOf<String?>(null) }
    var pageFailure by remember(sourceId) { mutableStateOf<String?>(null) }
    var query by rememberSaveable(sourceId) { mutableStateOf("") }
    var activeQuery by rememberSaveable(sourceId) { mutableStateOf("") }
    var opening by remember(sourceId) { mutableStateOf<String?>(null) }
    var busy by remember(sourceId) { mutableStateOf(false) }
    var loadingMore by remember(sourceId) { mutableStateOf(false) }

    suspend fun load(search: String, page: Int = 1, append: Boolean = false) {
        val target = source ?: return
        val trimmed = search.trim()
        if (append) {
            loadingMore = true
            pageFailure = null
        } else {
            busy = true
            failure = null
            // Remember the attempt, not only the success: a retry must repeat
            // the query that failed rather than the previous successful one.
            activeQuery = trimmed
        }
        runCatching {
            withContext(Dispatchers.IO) { target.listing(trimmed, page) }
        }.onSuccess { result ->
            feed = if (append) {
                (feed ?: SourceFeed()).append(result, requestedPage = page)
            } else {
                SourceFeed().append(result, requestedPage = page)
            }
        }.onFailure {
            val message = it.message ?: context.getString(R.string.error_unknown)
            if (append) {
                pageFailure = context.getString(R.string.source_load_more_failed, message)
            } else {
                failure = context.getString(R.string.source_load_failed, message)
                feed = null
            }
        }
        if (append) loadingMore = false else busy = false
    }

    fun loadMore() {
        val current = feed ?: return
        if (busy || loadingMore || !current.hasNextPage) return
        scope.launch {
            load(activeQuery, page = current.nextPage, append = true)
        }
    }

    // activeQuery survives rotation; reloading popular here would silently throw
    // away a search the user is looking at. The effect is keyed by source only,
    // so changing the query later still goes through the search action. The
    // presence flag re-runs it once an asynchronous extension warm-up finishes.
    LaunchedEffect(sourceId, source != null) { load(activeQuery) }

    fun open(manga: SManga) {
        if (opening != null) return
        scope.launch {
            opening = manga.url
            failure = null
            val target = source
            val result = if (target == null) {
                Result.failure(IllegalStateException(context.getString(R.string.source_missing_body)))
            } else {
                runCatching {
                    withContext(Dispatchers.IO) {
                        ShelfImporter(target, Graph.library).save(manga, inLibrary = false)
                    }
                }
            }
            opening = null
            result.getOrNull()?.let { (id, _) -> onOpen(id) }
                ?: run {
                    failure = context.getString(
                        R.string.source_open_failed,
                        manga.title,
                        result.exceptionOrNull()?.message
                            ?: context.getString(R.string.error_unknown),
                    )
                }
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = YSpace.pageBottom),
        modifier = Modifier
            .fillMaxSize()
            .testTag("source")
            .statusBarsPadding(),
    ) {
        item {
            YTopBar(
                title = source?.let { sourceLabel(it.id, it.name) }
                    ?: stringResource(R.string.source_missing),
                subtitle = source?.language?.uppercase(),
                leading = {
                    YIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        label = stringResource(R.string.action_back),
                        onClick = onBack,
                    )
                },
            )
        }

        if (source == null) {
            item {
                YEmptyState(
                    title = stringResource(R.string.source_missing),
                    body = stringResource(R.string.source_missing_body),
                    modifier = Modifier.padding(horizontal = YSpace.gutter),
                )
            }
            return@LazyColumn
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.source_search_hint)) },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null)
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = { scope.launch { load(query) } },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = YSpace.gutter, vertical = YSpace.sm)
                    .testTag("source-search"),
            )
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = YSpace.gutter, vertical = YSpace.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else if (activeQuery.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.source_search_results, activeQuery),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (activeQuery.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.source_show_popular),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(YSpace.sm))
                            .clickable(enabled = !busy) {
                                query = ""
                                scope.launch { load("") }
                            }
                            .padding(horizontal = YSpace.sm, vertical = YSpace.xs),
                    )
                }
            }
        }

        when {
            failure != null -> item {
                YEmptyState(
                    title = stringResource(R.string.source_unavailable),
                    body = failure.orEmpty(),
                    modifier = Modifier.padding(horizontal = YSpace.gutter),
                    actionLabel = stringResource(R.string.action_retry),
                    onAction = { scope.launch { load(activeQuery) } },
                )
            }

            feed == null -> item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(YSpace.xxl),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }

            feed?.mangas.orEmpty().isEmpty() -> item {
                YEmptyState(
                    title = stringResource(R.string.source_empty),
                    body = stringResource(R.string.source_empty_body, source.name),
                    modifier = Modifier.padding(horizontal = YSpace.gutter),
                    actionLabel = stringResource(R.string.action_retry),
                    onAction = { scope.launch { load(activeQuery) } },
                )
            }

            else -> items(feed?.mangas.orEmpty(), key = { it.url }) { manga ->
                SourceRow(
                    manga = manga,
                    inLibrary = owned.contains(mangaId(source.id, manga.url)),
                    busy = opening == manga.url,
                    onClick = { open(manga) },
                )
            }
        }

        val loaded = feed
        if (loaded != null && loaded.mangas.isNotEmpty()) {
            item {
                SourceFooter(
                    count = loaded.mangas.size,
                    hasNextPage = loaded.hasNextPage,
                    loading = loadingMore,
                    failure = pageFailure,
                    onLoadMore = { loadMore() },
                )
            }
        }
    }
}

/**
 * The end of the feed: how many titles are loaded, and either the next page's
 * control or a retry that does not throw the already-loaded pages away.
 */
@Composable
private fun SourceFooter(
    count: Int,
    hasNextPage: Boolean,
    loading: Boolean,
    failure: String?,
    onLoadMore: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = YSpace.gutter, vertical = YSpace.lg),
    ) {
        Text(
            text = pluralStringResource(R.plurals.title_count, count, count),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        when {
            failure != null -> {
                Spacer(Modifier.height(YSpace.xs))
                Text(
                    text = failure,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(YSpace.xs))
                Text(
                    text = stringResource(R.string.action_retry),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(YSpace.sm))
                        .clickable(enabled = !loading, onClick = onLoadMore)
                        .padding(horizontal = YSpace.sm, vertical = YSpace.xs),
                )
            }

            hasNextPage && loading -> {
                Spacer(Modifier.height(YSpace.sm))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(YSpace.sm))
                    Text(
                        text = stringResource(R.string.source_loading_more),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            hasNextPage -> {
                Spacer(Modifier.height(YSpace.xs))
                Text(
                    text = stringResource(R.string.source_load_more),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(YSpace.sm))
                        .clickable(onClick = onLoadMore)
                        .padding(horizontal = YSpace.sm, vertical = YSpace.xs),
                )
            }
        }
    }
}

@Composable
private fun SourceRow(
    manga: SManga,
    inLibrary: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceVariant)
    val request = remember(manga.coverUrl) {
        ImageRequest.Builder(context)
            .data(manga.coverUrl)
            .apply {
                RemoteImageHeaders.forUrl(manga.coverUrl).forEach { (name, value) ->
                    addHeader(name, value)
                }
            }
            .build()
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !busy, onClick = onClick)
            .padding(horizontal = YSpace.gutter, vertical = YSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = request,
            contentDescription = null,
            placeholder = placeholder,
            error = placeholder,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier
                .size(width = 56.dp, height = 76.dp)
                .clip(RoundedCornerShape(YSpace.sm)),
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
                    busy -> stringResource(R.string.source_opening)
                    inLibrary -> stringResource(R.string.browse_in_library)
                    else -> manga.author ?: stringResource(R.string.source_tap_to_open)
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (inLibrary) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        YBadge(text = stringResource(R.string.badge_remote))
    }
}
