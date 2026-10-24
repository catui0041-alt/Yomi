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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.yomi.BuildConfig
import app.yomi.Graph
import app.yomi.data.BackupCodec
import app.yomi.data.BackupStore
import app.yomi.data.StorageTools
import app.yomi.design.YCard
import app.yomi.design.YRadius
import app.yomi.design.YSpace
import app.yomi.design.YSectionHeader
import app.yomi.design.YSize
import app.yomi.design.YTopBar
import app.yomi.ui.common.openGuide
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings and provenance.
 *
 * Nothing here is a switch that does not exist yet: unfinished capabilities are
 * described as unfinished, because a dead toggle is a promise the app breaks on
 * the first tap.
 */
@Composable
fun MoreScreen(
    onReplayWelcome: () -> Unit,
    onOpenGuide: (Long, String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chosenTree by Graph.shelfLocation.tree.collectAsState()

    var backupBusy by remember { mutableStateOf(false) }
    var backupStatus by remember { mutableStateOf<String?>(null) }
    var cacheBytes by remember { mutableStateOf<Long?>(null) }
    var cacheBusy by remember { mutableStateOf(false) }
    var cacheStatus by remember { mutableStateOf<String?>(null) }
    var guideBusy by remember { mutableStateOf(false) }
    var guideStatus by remember { mutableStateOf<String?>(null) }

    fun startGuide() {
        if (guideBusy) return
        guideBusy = true
        guideStatus = null
        scope.launch {
            val result = runCatching { openGuide() }
            guideBusy = false
            result.onSuccess { onOpenGuide(it.mangaId, it.chapterUrl) }
                .onFailure {
                    guideStatus = "The guide could not be prepared: ${it.message ?: "unknown error"}"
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
                    "That folder cannot be kept across restarts; choose another.",
                    Toast.LENGTH_LONG,
                ).show()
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
                        val chapters = snapshot.titles.sumOf { it.chapters.size }
                        "Backup saved: ${plural(snapshot.titles.size, "title", "titles")} · " +
                            "${plural(chapters, "chapter", "chapters")}."
                    }
                }
                backupStatus = result.getOrElse {
                    "Export failed: ${it.message ?: it::class.simpleName}"
                }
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
                        val report = Graph.library.restore(backup)
                        "Restored ${plural(report.restored, "title", "titles")} " +
                            "(${report.added} new, ${report.updated} updated) · " +
                            "${plural(report.chapters, "chapter", "chapters")}."
                    }
                }
                backupStatus = result.getOrElse {
                    "Restore failed: ${it.message ?: it::class.simpleName}"
                }
                backupBusy = false
            }
        }
    }

    LaunchedEffect(Unit) {
        cacheBytes = withContext(Dispatchers.IO) { StorageTools.bytesIn(context.cacheDir) }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = YSpace.gutter, end = YSpace.gutter, bottom = YSpace.pageBottom),
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        item {
            YTopBar(
                title = "More",
                subtitle = "Sources, storage, about",
                horizontalPadding = 0.dp,
            )
        }

        item {
            YSectionHeader(title = "Sources", supporting = "What can provide chapters")
            YCard {
                Graph.sources().all().forEachIndexed { index, source ->
                    if (index > 0) Spacer(Modifier.height(YSpace.md))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(source.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = source.id,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = "Installed",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(Modifier.height(YSpace.md))
                Text(
                    text = "Remote extensions are not wired up in this version. The source " +
                        "interface they will implement already exists, so adding them changes " +
                        "no screen.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            YSectionHeader(
                title = "Welcome & guide",
                supporting = "The first-run path, always available again",
            )
            YCard {
                Text(
                    text = "The built-in guide is twelve original pages, imported through the " +
                        "same source contract as a real shelf. Opening it proves the reader, the " +
                        "chapter list and progress saving on this device — with no files and no " +
                        "connection. It can be removed from the shelf like any other title.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(YSpace.md))
                MoreAction(
                    label = if (guideBusy) "Preparing the guide…" else "Open the field guide",
                    enabled = !guideBusy,
                    onClick = { startGuide() },
                )
                Spacer(Modifier.height(YSpace.xs))
                MoreAction(
                    label = "Replay the welcome screen",
                    enabled = !guideBusy,
                    onClick = onReplayWelcome,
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
                title = "Backup",
                supporting = "Carry the library, history and progress to another device",
            )
            YCard {
                Text(
                    text = "A backup is a versioned JSON document. Restoring merges it " +
                        "with this device: nothing is deleted, and the later reading " +
                        "position wins. Covers that point at another device's files may " +
                        "not load, but titles and progress are kept.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(YSpace.md))
                MoreAction(
                    label = if (backupBusy) "Working…" else "Export backup",
                    enabled = !backupBusy,
                    onClick = {
                        exportBackup.launch("yomi-backup-${LocalDate.now()}.json")
                    },
                )
                Spacer(Modifier.height(YSpace.xs))
                MoreAction(
                    label = "Restore backup",
                    enabled = !backupBusy,
                    onClick = {
                        importBackup.launch(
                            arrayOf("application/json", "text/plain", "application/octet-stream"),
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
            YSectionHeader(title = "Storage", supporting = "Where this device keeps its shelf")
            YCard {
                Text(
                    text = Graph.local().shelfPath(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(YSpace.sm))
                Text(
                    text = if (chosenTree == null) {
                        "App-private. No storage permission is requested, and no file " +
                            "leaves the device except a backup you export yourself."
                    } else {
                        "Read in place through the system picker. Only archives are cached " +
                            "temporarily while reading; nothing is uploaded."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(YSpace.md))
                MoreAction(
                    label = if (chosenTree == null) "Choose a folder" else "Choose another folder",
                    onClick = { chooseFolder.launch(null) },
                )
                if (chosenTree != null) {
                    Spacer(Modifier.height(YSpace.xs))
                    MoreAction(
                        label = "Use the app folder",
                        onClick = { Graph.shelfLocation.clear() },
                    )
                }
                Spacer(Modifier.height(YSpace.sm))
                Text(
                    text = "After changing the folder, scan the shelf from Library.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            YSectionHeader(
                title = "Temporary files",
                supporting = "Extracted archives and image cache",
            )
            YCard {
                Text(
                    text = when (val bytes = cacheBytes) {
                        null -> "Calculating…"
                        else -> StorageTools.formatBytes(bytes)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(YSpace.xs))
                Text(
                    text = "Clearing these files never touches the database, your reading " +
                        "progress, or the folder you chose. They are rebuilt on demand.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(YSpace.md))
                MoreAction(
                    label = if (cacheBusy) "Clearing…" else "Clear cache",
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
                                "Freed ${StorageTools.formatBytes(freed)}."
                            } else {
                                "Nothing to clear."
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
            YSectionHeader(title = "Reader")
            YCard {
                Text(
                    text = "Vertical webtoon, left-to-right and right-to-left pages, two-page " +
                        "spreads in landscape, and progress saved per chapter. Tap the sides to " +
                        "turn a page and the middle to hide the controls. A chapter is marked " +
                        "read only when its last page is reached.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            YSectionHeader(title = "About")
            YCard {
                Text("Yomi", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(YSpace.md))
                Text(
                    text = "Yomi is proprietary software. Its libraries remain under their own " +
                        "licenses; see NOTICE.md in the source repository.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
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

private fun plural(count: Int, one: String, many: String): String =
    if (count == 1) "1 $one" else "$count $many"
