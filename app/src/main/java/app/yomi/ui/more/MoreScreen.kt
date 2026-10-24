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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import app.yomi.BuildConfig
import app.yomi.Graph
import app.yomi.design.YCard
import app.yomi.design.YRadius
import app.yomi.design.YSpace
import app.yomi.design.YSectionHeader
import app.yomi.design.YTopBar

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
    val chosenTree by Graph.shelfLocation.tree.collectAsState()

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
                            "leaves the device."
                    } else {
                        "Read in place through the system picker. Only archives are cached " +
                            "temporarily while reading; nothing is uploaded."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(YSpace.md))
                ShelfAction(
                    label = if (chosenTree == null) "Choose a folder" else "Choose another folder",
                    onClick = { chooseFolder.launch(null) },
                )
                if (chosenTree != null) {
                    Spacer(Modifier.height(YSpace.xs))
                    ShelfAction(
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
private fun ShelfAction(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(RoundedCornerShape(YRadius.control))
            .clickable(onClick = onClick)
            .padding(vertical = YSpace.xs),
    )
}
