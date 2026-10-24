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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import app.yomi.BuildConfig
import app.yomi.Graph
import app.yomi.data.BackupCodec
import app.yomi.data.BackupStore
import app.yomi.data.StorageTools
import app.yomi.design.YCard
import app.yomi.design.YRadius
import app.yomi.design.YSpace
import app.yomi.design.YSectionHeader
import app.yomi.design.YTopBar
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
fun MoreScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chosenTree by Graph.shelfLocation.tree.collectAsState()

    var backupBusy by remember { mutableStateOf(false) }
    var backupStatus by remember { mutableStateOf<String?>(null) }
    var cacheBytes by remember { mutableStateOf<Long?>(null) }
    var cacheBusy by remember { mutableStateOf(false) }
    var cacheStatus by remember { mutableStateOf<String?>(null) }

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
                        "Backup saved: ${snapshot.titles.size} titles · $chapters chapters."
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
                        "Restored ${report.restored} titles " +
                            "(${report.added} new, ${report.updated} updated) · " +
                            "${report.chapters} chapters."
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
            YTopBar(title = "More", subtitle = "Sources, storage, about")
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
                    text = "Vertical and horizontal layouts, right-to-left manga, two-page " +
                        "spreads in landscape, progress saved per chapter, and a chapter " +
                        "marked read only on its last page.",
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
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = if (enabled) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        },
        modifier = Modifier
            .clip(RoundedCornerShape(YRadius.control))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = YSpace.xs),
    )
}
