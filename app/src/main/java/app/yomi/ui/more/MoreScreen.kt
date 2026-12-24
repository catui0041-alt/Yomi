package app.yomi.ui.more

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.rounded.Download
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yomi.BuildConfig
import app.yomi.Graph
import app.yomi.R
import app.yomi.data.BackupCodec
import app.yomi.data.AppAppearance
import app.yomi.data.BackupPreview
import app.yomi.data.BackupSnapshot
import app.yomi.data.BackupStore
import app.yomi.data.StorageTools
import app.yomi.design.YActionButton
import app.yomi.design.YActionStyle
import app.yomi.design.YBadge
import app.yomi.design.YCard
import app.yomi.design.YRadius
import app.yomi.design.YSpace
import app.yomi.design.YSectionHeader
import app.yomi.design.YSize
import app.yomi.design.YTopBar
import app.yomi.ui.common.openGuide
import app.yomi.ui.common.sourceLabel
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings and provenance.
 *
 * Nothing here is a switch that does not exist yet: unfinished capabilities are
 * described as unfinished, because a dead toggle is a promise the app breaks on
 * the first tap. The welcome gate is gone; the guide remains an optional action.
 */
@Composable
fun MoreScreen(
    onOpenGuide: (Long, String) -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chosenTree by Graph.shelfLocation.tree.collectAsState()
    val appearance by Graph.appearanceSettings.appearance.collectAsState()

    var backupBusy by remember { mutableStateOf(false) }
    var backupStatus by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<Pair<BackupSnapshot, BackupPreview>?>(null) }
    var cacheBytes by remember { mutableStateOf<Long?>(null) }
    var cacheBusy by remember { mutableStateOf(false) }
    var cacheStatus by remember { mutableStateOf<String?>(null) }
    var guideBusy by remember { mutableStateOf(false) }
    var guideStatus by remember { mutableStateOf<String?>(null) }

    var extensions by remember { mutableStateOf<List<app.yomi.extensions.ExtensionRecord>>(emptyList()) }
    var installing by remember { mutableStateOf(false) }
    var extensionStatus by remember { mutableStateOf<String?>(null) }
    var removeTarget by remember {
        mutableStateOf<app.yomi.extensions.ExtensionRecord?>(null)
    }

    fun refreshExtensions() {
        extensions = Graph.extensions().installed()
    }

    LaunchedEffect(Unit) { refreshExtensions() }

    fun startGuide() {
        if (guideBusy) return
        guideBusy = true
        guideStatus = null
        scope.launch {
            val result = runCatching { openGuide() }
            guideBusy = false
            result.onSuccess { onOpenGuide(it.mangaId, it.chapterUrl) }
                .onFailure {
                    guideStatus = context.getString(
                        R.string.more_guide_failed,
                        it.message ?: context.getString(R.string.error_unknown),
                    )
                }
        }
    }

    val chooseFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }.onSuccess {
                Graph.shelfLocation.useTree(uri)
            }.onFailure {
                Toast.makeText(
                    context,
                    context.getString(R.string.library_folder_failed),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    val installExtension = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            installing = true
            extensionStatus = null
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching { Graph.extensions().install(uri) }
                }
                installing = false
                refreshExtensions()
                extensionStatus = result.fold(
                    onSuccess = {
                        context.getString(R.string.more_extension_installed, it.name)
                    },
                    onFailure = {
                        context.getString(
                            R.string.more_extension_install_failed,
                            it.message ?: it::class.simpleName
                                ?: context.getString(R.string.error_unknown),
                        )
                    },
                )
            }
        }
    }

    val exportBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            backupBusy = true
            backupStatus = null
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val snapshot = Graph.library.snapshot()
                        val json = BackupCodec.encode(snapshot)
                        BackupStore(context.contentResolver).write(uri, json)
                        val titles = context.resources.getQuantityString(
                            R.plurals.title_count,
                            snapshot.titles.size,
                            snapshot.titles.size,
                        )
                        val chapters = context.resources.getQuantityString(
                            R.plurals.chapter_count,
                            snapshot.titles.sumOf { it.chapters.size },
                            snapshot.titles.sumOf { it.chapters.size },
                        )
                        context.getString(R.string.backup_saved, titles, chapters)
                    }.getOrElse {
                        context.getString(
                            R.string.backup_export_failed,
                            it.message ?: it::class.simpleName
                                ?: context.getString(R.string.error_unknown),
                        )
                    }
                }
                backupStatus = result
                backupBusy = false
            }
        }
    }

    val importBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            backupBusy = true
            backupStatus = null
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = BackupStore(context.contentResolver).read(uri)
                        val backup = BackupCodec.decode(text)
                        val preview = Graph.library.previewRestore(backup)
                        backup to preview
                    }
                }
                backupBusy = false
                result.onSuccess { pendingRestore = it }
                    .onFailure {
                        backupStatus = context.getString(
                            R.string.backup_restore_failed,
                            it.message ?: it::class.simpleName
                                ?: context.getString(R.string.error_unknown),
                        )
                    }
            }
        }
    }

    fun confirmRestore() {
        val pending = pendingRestore ?: return
        pendingRestore = null
        backupBusy = true
        backupStatus = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val report = Graph.library.restore(pending.first)
                    val titles = context.getString(
                        R.string.backup_restored_titles,
                        report.restored,
                        report.added,
                        report.updated,
                    )
                    val chapters = context.resources.getQuantityString(
                        R.plurals.chapter_count,
                        report.chapters,
                        report.chapters,
                    )
                    context.getString(R.string.backup_restored, titles, chapters)
                }.getOrElse {
                    context.getString(
                        R.string.backup_restore_failed,
                        it.message ?: it::class.simpleName
                            ?: context.getString(R.string.error_unknown),
                    )
                }
            }
            backupStatus = result
            backupBusy = false
        }
    }

    LaunchedEffect(Unit) {
        cacheBytes = withContext(Dispatchers.IO) { StorageTools.bytesIn(context.cacheDir) }
    }

    LazyColumn(
        contentPadding = PaddingValues(
            start = YSpace.gutter,
            end = YSpace.gutter,
            bottom = YSpace.pageBottom,
        ),
        modifier = Modifier
            .fillMaxSize()
            .testTag("more")
            .statusBarsPadding(),
    ) {
        item {
            YTopBar(
                title = stringResource(R.string.more_title),
                subtitle = stringResource(R.string.more_subtitle),
                horizontalPadding = 0.dp,
            )
        }

        item {
            YSectionHeader(
                title = stringResource(R.string.more_appearance),
                supporting = stringResource(R.string.more_appearance_supporting),
            )
            YCard {
                Column(modifier = Modifier.selectableGroup()) {
                    AppAppearance.entries.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = YSize.touchTarget)
                                .clip(RoundedCornerShape(YRadius.control))
                                .selectable(
                                    selected = appearance == option,
                                    role = Role.RadioButton,
                                    onClick = { Graph.appearanceSettings.select(option) },
                                )
                                .padding(horizontal = YSpace.sm, vertical = YSpace.xs),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(YSpace.sm),
                        ) {
                            RadioButton(selected = appearance == option, onClick = null)
                            Text(
                                text = stringResource(
                                    when (option) {
                                        AppAppearance.Dark -> R.string.appearance_dark
                                        AppAppearance.Light -> R.string.appearance_light
                                        AppAppearance.System -> R.string.appearance_system
                                    },
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
            }
        }

        item {
            YSectionHeader(
                title = stringResource(R.string.more_extensions),
                supporting = stringResource(R.string.more_extensions_supporting),
            )
            YCard {
                Text(
                    text = stringResource(R.string.more_extensions_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(YSpace.md))
                MoreAction(
                    label = stringResource(
                        if (installing) {
                            R.string.more_extension_installing
                        } else {
                            R.string.more_extension_install
                        },
                    ),
                    enabled = !installing,
                    onClick = {
                        installExtension.launch(
                            arrayOf(
                                "application/vnd.android.package-archive",
                                "application/octet-stream",
                                "*/*",
                            ),
                        )
                    },
                )
                if (extensionStatus != null) {
                    Spacer(Modifier.height(YSpace.sm))
                    Text(
                        text = extensionStatus.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (extensions.isEmpty()) {
                    Spacer(Modifier.height(YSpace.md))
                    Text(
                        text = stringResource(R.string.more_extension_none),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    extensions.forEach { record ->
                        Spacer(Modifier.height(YSpace.lg))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = record.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.more_extension_meta,
                                        record.versionName,
                                        record.sourceCount,
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            YBadge(
                                text = stringResource(
                                    when {
                                        !record.enabled -> R.string.more_extension_disabled
                                        record.trusted -> R.string.more_extension_trusted
                                        else -> R.string.more_extension_untrusted
                                    },
                                ),
                                accent = record.enabled && record.trusted,
                            )
                        }
                        if (record.sourceNames.isNotEmpty()) {
                            Spacer(Modifier.height(YSpace.xs))
                            Text(
                                text = record.sourceNames.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val failure = record.error
                        if (failure != null) {
                            Spacer(Modifier.height(YSpace.xs))
                            Text(
                                text = failure,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(YSpace.lg)) {
                            ExtensionAction(
                                label = stringResource(
                                    if (record.enabled) {
                                        R.string.more_extension_disable
                                    } else {
                                        R.string.more_extension_enable
                                    },
                                ),
                                onClick = {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            Graph.extensions()
                                                .setEnabled(record.packageName, !record.enabled)
                                        }
                                        refreshExtensions()
                                    }
                                },
                            )
                            ExtensionAction(
                                label = stringResource(R.string.more_extension_remove),
                                onClick = { removeTarget = record },
                            )
                        }
                    }
                }
            }
        }

        item {
            YSectionHeader(
                title = stringResource(R.string.more_sources),
                supporting = stringResource(R.string.more_sources_supporting),
            )
            YCard {
                Graph.sources().all().forEachIndexed { index, source ->
                    if (index > 0) Spacer(Modifier.height(YSpace.md))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sourceLabel(source.id, source.name),
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = source.id,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = stringResource(R.string.more_installed),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(Modifier.height(YSpace.md))
                Text(
                    text = stringResource(R.string.more_remote_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            YSectionHeader(
                title = stringResource(R.string.more_guide),
                supporting = stringResource(R.string.more_guide_supporting),
            )
            YCard {
                Text(
                    text = stringResource(R.string.more_guide_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(YSpace.md))
                MoreAction(
                    label = stringResource(
                        if (guideBusy) R.string.more_preparing_guide else R.string.more_open_guide,
                    ),
                    enabled = !guideBusy,
                    onClick = { startGuide() },
                )
                if (guideStatus != null) {
                    Spacer(Modifier.height(YSpace.sm))
                    Text(
                        text = guideStatus.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        item {
            YSectionHeader(
                title = stringResource(R.string.more_backup),
                supporting = stringResource(R.string.more_backup_supporting),
            )
            YCard {
                Text(
                    text = stringResource(R.string.more_backup_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(YSpace.md))
                MoreAction(
                    label = stringResource(
                        if (backupBusy) R.string.more_working else R.string.more_export_backup,
                    ),
                    enabled = !backupBusy,
                    onClick = {
                        exportBackup.launch("yomi-backup-${LocalDate.now()}.json")
                    },
                )
                Spacer(Modifier.height(YSpace.xs))
                MoreAction(
                    label = stringResource(R.string.more_restore_backup),
                    enabled = !backupBusy,
                    onClick = {
                        importBackup.launch(
                            arrayOf(
                                "application/json",
                                "text/plain",
                                "application/octet-stream",
                            ),
                        )
                    },
                )
                if (backupStatus != null) {
                    Spacer(Modifier.height(YSpace.sm))
                    Text(
                        text = backupStatus.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            YSectionHeader(
                title = stringResource(R.string.more_history),
                supporting = stringResource(R.string.more_history_supporting),
            )
            YCard {
                YActionButton(
                    label = stringResource(R.string.more_history_open),
                    onClick = onOpenHistory,
                    icon = Icons.Outlined.History,
                    style = YActionStyle.Tonal,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item {
            YSectionHeader(
                title = stringResource(R.string.more_downloads),
                supporting = stringResource(R.string.more_downloads_supporting),
            )
            YCard {
                YActionButton(
                    label = stringResource(R.string.more_downloads_open),
                    onClick = onOpenDownloads,
                    icon = Icons.Rounded.Download,
                    style = YActionStyle.Tonal,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        item {
            YSectionHeader(
                title = stringResource(R.string.more_storage),
                supporting = stringResource(R.string.more_storage_supporting),
            )
            YCard {
                Text(
                    text = Graph.local().shelfPath(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(YSpace.sm))
                Text(
                    text = stringResource(
                        if (chosenTree == null) {
                            R.string.more_storage_private
                        } else {
                            R.string.more_storage_saf
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(YSpace.md))
                MoreAction(
                    label = stringResource(
                        if (chosenTree == null) {
                            R.string.more_choose_folder
                        } else {
                            R.string.more_choose_another_folder
                        },
                    ),
                    onClick = { chooseFolder.launch(null) },
                )
                if (chosenTree != null) {
                    Spacer(Modifier.height(YSpace.xs))
                    MoreAction(
                        label = stringResource(R.string.more_use_app_folder),
                        onClick = { Graph.shelfLocation.clear() },
                    )
                }
                Spacer(Modifier.height(YSpace.sm))
                Text(
                    text = stringResource(R.string.more_scan_after_change),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            YSectionHeader(
                title = stringResource(R.string.more_temp_files),
                supporting = stringResource(R.string.more_temp_supporting),
            )
            YCard {
                Text(
                    text = when (val bytes = cacheBytes) {
                        null -> stringResource(R.string.more_calculating)
                        else -> StorageTools.formatBytes(bytes)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(YSpace.xs))
                Text(
                    text = stringResource(R.string.more_clear_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(YSpace.md))
                MoreAction(
                    label = stringResource(
                        if (cacheBusy) R.string.more_clearing else R.string.more_clear_cache,
                    ),
                    enabled = !cacheBusy && (cacheBytes ?: 0L) > 0L,
                    onClick = {
                        cacheBusy = true
                        cacheStatus = null
                        scope.launch {
                            val freed = withContext(Dispatchers.IO) {
                                val before = StorageTools.bytesIn(context.cacheDir)
                                StorageTools.clear(context.cacheDir)
                                val after = StorageTools.bytesIn(context.cacheDir)
                                (before - after).coerceAtLeast(0)
                            }
                            cacheBytes = withContext(Dispatchers.IO) {
                                StorageTools.bytesIn(context.cacheDir)
                            }
                            cacheStatus = if (freed > 0) {
                                context.getString(
                                    R.string.more_freed,
                                    StorageTools.formatBytes(freed),
                                )
                            } else {
                                context.getString(R.string.more_nothing_to_clear)
                            }
                            cacheBusy = false
                        }
                    },
                )
                if (cacheStatus != null) {
                    Spacer(Modifier.height(YSpace.sm))
                    Text(
                        text = cacheStatus.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            YSectionHeader(title = stringResource(R.string.more_reader))
            YCard {
                Text(
                    text = stringResource(R.string.more_reader_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            YSectionHeader(title = stringResource(R.string.more_about))
            YCard {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(
                        R.string.more_version,
                        BuildConfig.VERSION_NAME,
                        BuildConfig.VERSION_CODE,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(YSpace.md))
                Text(
                    text = stringResource(R.string.more_license),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    val target = removeTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text(stringResource(R.string.more_extension_remove_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.more_extension_remove_body,
                        target.name,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        removeTarget = null
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                Graph.extensions().remove(target.packageName)
                            }
                            refreshExtensions()
                        }
                    },
                ) {
                    Text(stringResource(R.string.more_extension_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { removeTarget = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    val restore = pendingRestore
    if (restore != null) {
        val preview = restore.second
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text(stringResource(R.string.library_restore_preview_title)) },
            text = {
                Column {
                    Text(
                        stringResource(
                            R.string.library_restore_preview_titles,
                            preview.newTitles,
                            preview.updatedTitles,
                        ),
                    )
                    Spacer(Modifier.height(YSpace.xs))
                    Text(stringResource(R.string.library_restore_preview_chapters, preview.chapters))
                    if (preview.newCategories > 0) {
                        Spacer(Modifier.height(YSpace.xs))
                        Text(
                            stringResource(
                                R.string.library_restore_preview_categories,
                                preview.newCategories,
                            ),
                        )
                    }
                    Spacer(Modifier.height(YSpace.sm))
                    Text(
                        text = stringResource(R.string.library_restore_preview_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { confirmRestore() }) {
                    Text(stringResource(R.string.library_restore_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun ExtensionAction(
    label: String,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .defaultMinSize(minHeight = YSize.touchTarget)
            .clip(RoundedCornerShape(YRadius.control))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = YSpace.sm),
    )
}

@Composable
private fun MoreAction(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = YSize.touchTarget)
            .clip(RoundedCornerShape(YRadius.control))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = YSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
