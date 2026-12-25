package app.yomi.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Close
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yomi.Graph
import app.yomi.R
import app.yomi.data.ShelfImporter
import app.yomi.design.YActionButton
import app.yomi.design.YBadge
import app.yomi.design.YEmptyState
import app.yomi.design.YIconButton
import app.yomi.design.YRadius
import app.yomi.design.YSpace
import app.yomi.design.YTopBar
import app.yomi.source.SManga
import app.yomi.source.SearchGeneration
import app.yomi.source.SourceSearchOutcome
import app.yomi.source.mangaId
import app.yomi.source.mihon.RemoteImageHeaders
import app.yomi.source.searchAllSourcesFlow
import app.yomi.ui.common.sourceBadge
import app.yomi.ui.common.sourceLabel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * One query across every installed source.
 *
 * Sources are searched in parallel and a failing source is reported beside the
 * results instead of replacing them. Tapping a title goes through the same
 * [ShelfImporter] as a single-source browse, so the reader, progress and backup
 * paths never learn that this screen exists.
 */
@Composable
fun GlobalSearchScreen(
    onOpen: (Long) -> Unit,
    onBack: () -> Unit,
    initialQuery: String = "",
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val revision by Graph.extensionRevision.collectAsState()
    val sources = remember(revision) { Graph.sources().all() }
    val libraryIds by Graph.library.observeLibrary().collectAsState(initial = emptyList())
    val owned = remember(libraryIds) { libraryIds.map { it.id }.toSet() }
    val generation = remember { SearchGeneration() }

    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var activeQuery by rememberSaveable { mutableStateOf(initialQuery.trim()) }
    var request by remember { mutableStateOf(0) }
    var outcomes by remember { mutableStateOf<List<SourceSearchOutcome>?>(null) }
    var expected by remember { mutableStateOf(0) }
    var searchFailure by remember { mutableStateOf<String?>(null) }
    var opening by remember { mutableStateOf<String?>(null) }
    var openFailure by remember { mutableStateOf<String?>(null) }

    // A search screen that opens without the keyboard makes the user tap the
    // field before typing the thing they came to type.
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboard?.show()
    }

    // Keyed by the submitted query, so typing never starts a request and a new
    // query cancels the one still running. The retry counter re-runs the same
    // query without pretending it changed. Every run gets a fresh generation
    // token; batches are applied only while that token is still the newest, so
    // a late result from an older query can never overwrite a newer one. The
    // flow runs on IO, while this collector stays on main as the sole writer.
    LaunchedEffect(activeQuery, request, revision) {
        if (activeQuery.isBlank()) return@LaunchedEffect
        val token = generation.begin()
        searchFailure = null
        openFailure = null
        outcomes = emptyList()
        expected = sources.size
        try {
            searchAllSourcesFlow(sources, activeQuery)
                .flowOn(Dispatchers.IO)
                .collect { batch ->
                    if (generation.isCurrent(token)) {
                        outcomes = outcomes.orEmpty() + batch
                    }
                }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            if (generation.isCurrent(token)) {
                searchFailure = error.message ?: context.getString(R.string.error_unknown)
            }
        }
    }

    fun submit() {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        generation.begin()
        activeQuery = trimmed
        request += 1
    }

    fun retry() {
        generation.begin()
        request += 1
    }

    fun open(sourceId: String, manga: SManga) {
        val key = "$sourceId\u0000${manga.url}"
        if (opening != null) return
        scope.launch {
            opening = key
            openFailure = null
            val source = sources.firstOrNull { it.id == sourceId }
            val result = if (source == null) {
                Result.failure(
                    IllegalStateException(context.getString(R.string.source_missing_body)),
                )
            } else {
                runCatching {
                    withContext(Dispatchers.IO) {
                        ShelfImporter(source, Graph.library).save(manga, inLibrary = false)
                    }
                }
            }
            opening = null
            result.getOrNull()?.let { (id, _) -> onOpen(id) } ?: run {
                openFailure = context.getString(
                    R.string.source_open_failed,
                    manga.title,
                    result.exceptionOrNull()?.message
                        ?: context.getString(R.string.error_unknown),
                )
            }
        }
    }

    val results = outcomes
    // A search is in flight while a submitted query has not yet delivered all
    // of its source outcomes. Deriving it avoids a second state that a
    // cancelled request could leave stuck in the wrong position.
    val searching = activeQuery.isNotBlank() &&
        searchFailure == null &&
        (results == null || results.size < expected)
    val answered = results.orEmpty().filter { it.answered }
    val hits = results.orEmpty().filter { it.mangas.isNotEmpty() }
    val failures = results.orEmpty().filterNot { it.answered }
    val total = results.orEmpty().sumOf { it.mangas.size }

    LazyColumn(
        contentPadding = PaddingValues(bottom = YSpace.pageBottom),
        modifier = Modifier
            .fillMaxSize()
            .testTag("global-search")
            .statusBarsPadding(),
    ) {
        item {
            YTopBar(
                title = stringResource(R.string.global_search_title),
                subtitle = pluralStringResource(
                    R.plurals.global_search_subtitle,
                    sources.size,
                    sources.size,
                ),
                leading = {
                    YIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        label = stringResource(R.string.action_back),
                        onClick = onBack,
                    )
                },
            )
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.global_search_hint)) },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null)
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        YIconButton(
                            icon = Icons.Rounded.Close,
                            label = stringResource(R.string.global_search_clear),
                            onClick = { query = "" },
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = YSpace.gutter, vertical = YSpace.sm)
                    .testTag("global-search-field"),
            )
        }

        if (openFailure != null) {
            item {
                Text(
                    text = openFailure.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = YSpace.gutter, vertical = YSpace.sm),
                )
            }
        }

        when {
            searchFailure != null -> item {
                YEmptyState(
                    title = stringResource(R.string.global_search_failed_title),
                    body = searchFailure.orEmpty(),
                    modifier = Modifier.padding(horizontal = YSpace.gutter),
                    actionLabel = stringResource(R.string.action_retry),
                    onAction = { retry() },
                )
            }

            searching && total == 0 -> {
                item { SearchingRow(count = sources.size) }
                if (failures.isNotEmpty()) {
                    item { FailureCard(failures = failures, onRetry = { retry() }) }
                }
            }

            results == null -> item {
                YEmptyState(
                    title = stringResource(R.string.global_search_intro_title),
                    body = stringResource(R.string.global_search_intro_body),
                    modifier = Modifier.padding(horizontal = YSpace.gutter),
                )
            }

            total == 0 -> {
                item {
                    YEmptyState(
                        title = stringResource(
                            if (answered.isEmpty()) {
                                R.string.global_search_failed_title
                            } else {
                                R.string.global_search_empty_title
                            },
                        ),
                        body = if (answered.isEmpty()) {
                            stringResource(R.string.global_search_failed_body)
                        } else {
                            stringResource(R.string.global_search_empty_body, activeQuery)
                        },
                        modifier = Modifier.padding(horizontal = YSpace.gutter),
                        actionLabel = stringResource(R.string.action_retry),
                        onAction = { retry() },
                    )
                }
                if (failures.isNotEmpty()) {
                    item { FailureCard(failures = failures, onRetry = { retry() }) }
                }
            }

            else -> {
                item {
                    SummaryRow(total = total, answered = answered.size)
                }
                hits.forEach { outcome ->
                    item(key = "source:${outcome.sourceId}") {
                        SourceHeader(outcome = outcome)
                    }
                    items(
                        items = outcome.mangas,
                        key = { manga -> "row:${outcome.sourceId}\u0000${manga.url}" },
                    ) { manga ->
                        val key = "${outcome.sourceId}\u0000${manga.url}"
                        ResultRow(
                            manga = manga,
                            inLibrary = owned.contains(mangaId(outcome.sourceId, manga.url)),
                            busy = opening == key,
                            onClick = { open(outcome.sourceId, manga) },
                        )
                    }
                }
                if (searching) {
                    item { SearchingRow(count = sources.size) }
                }
                if (failures.isNotEmpty()) {
                    item { FailureCard(failures = failures, onRetry = { retry() }) }
                }
            }
        }
    }
}

@Composable
private fun SearchingRow(count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = YSpace.gutter, vertical = YSpace.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(YSpace.md))
        Text(
            text = pluralStringResource(
                R.plurals.global_search_searching,
                count,
                count,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SummaryRow(total: Int, answered: Int) {
    val results = pluralStringResource(R.plurals.global_search_results, total, total)
    val sources = pluralStringResource(R.plurals.global_search_sources, answered, answered)
    Text(
        text = "$results · $sources",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = YSpace.gutter, vertical = YSpace.md),
    )
}

@Composable
private fun SourceHeader(outcome: SourceSearchOutcome) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = YSpace.gutter, end = YSpace.gutter, top = YSpace.lg, bottom = YSpace.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = sourceLabel(outcome.sourceId, outcome.sourceName),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(YSpace.sm))
        YBadge(text = sourceBadge(outcome.sourceId), accent = true)
        Spacer(Modifier.width(YSpace.sm))
        Text(
            text = pluralStringResource(
                R.plurals.title_count,
                outcome.mangas.size,
                outcome.mangas.size,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ResultRow(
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
            contentScale = ContentScale.Crop,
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
        when {
            busy -> CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )

            inLibrary -> YBadge(
                text = stringResource(R.string.browse_in_library),
                accent = true,
            )
        }
    }
}

@Composable
private fun FailureCard(failures: List<SourceSearchOutcome>, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = YSpace.gutter, vertical = YSpace.lg)
            .clip(RoundedCornerShape(YRadius.card))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(YSpace.lg),
        verticalArrangement = Arrangement.spacedBy(YSpace.sm),
    ) {
        Text(
            text = pluralStringResource(
                R.plurals.global_search_failures,
                failures.size,
                failures.size,
            ),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        failures.forEach { failure ->
            Column {
                Text(
                    text = sourceLabel(failure.sourceId, failure.sourceName),
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = failure.failure?.message
                        ?: stringResource(R.string.error_unknown),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        Text(
            text = stringResource(R.string.action_retry),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(RoundedCornerShape(YSpace.sm))
                .clickable(onClick = onRetry)
                .padding(horizontal = YSpace.sm, vertical = YSpace.xs),
        )
    }
}
