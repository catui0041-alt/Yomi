package app.yomi.ui.welcome

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.yomi.Graph
import app.yomi.data.ImportReport
import app.yomi.data.ShelfImporter
import app.yomi.design.YActionButton
import app.yomi.design.YActionStyle
import app.yomi.design.YBadge
import app.yomi.design.YMark
import app.yomi.design.YRadius
import app.yomi.design.YSpace
import app.yomi.ui.common.openGuide
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

private enum class WelcomeBusy { Folder, Guide }

/**
 * First run, in one screen.
 *
 * A local-first reader has a cold-start problem: someone who has just installed
 * it owns no folder shaped the way it expects, so an empty library is a dead end.
 * The welcome screen offers the two real doors — pick a manga folder, or read the
 * built-in guide — and says plainly where privacy stands. It never blocks: skip
 * is always available and the library repeats both doors in its empty state.
 */
@Composable
fun WelcomeScreen(
    onDone: () -> Unit,
    onOpenGuide: (Long, String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val importer = remember { ShelfImporter(Graph.local(), Graph.library) }

    var busy by remember { mutableStateOf<WelcomeBusy?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var report by remember { mutableStateOf<ImportReport?>(null) }
    var choseFolder by remember { mutableStateOf(false) }

    fun finish() {
        Graph.onboarding().complete()
        onDone()
    }

    val chooseFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = WelcomeBusy.Folder
        message = null
        report = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val kept = runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }.isSuccess
                    if (!kept) {
                        error("That folder cannot be kept across restarts. Choose another.")
                    }
                    Graph.shelfLocation.useTree(uri)
                    importer.importAll()
                }
            }
            busy = null
            result.onSuccess {
                choseFolder = true
                report = it
                message = when {
                    it.titles > 0 -> null
                    it.failures.isNotEmpty() -> it.failures.first()
                    else -> "That folder has no titles yet. Put one folder per manga inside, " +
                        "then choose it again — or continue and add files later."
                }
            }.onFailure {
                message = it.message ?: "That folder could not be read."
            }
        }
    }

    val startGuide = {
        if (busy == null) {
            busy = WelcomeBusy.Guide
            message = null
            scope.launch {
                val result = runCatching { openGuide() }
                busy = null
                result.onSuccess { destination ->
                    Graph.onboarding().complete()
                    onOpenGuide(destination.mangaId, destination.chapterUrl)
                }.onFailure {
                    message = "The guide could not be prepared: ${it.message ?: "unknown error"}"
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF22100A),
                        Color(0xFF0E1015),
                        Color(0xFF0B0C0F),
                    ),
                ),
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x33FF7A45), Color.Transparent),
                    center = Offset(size.width * 0.85f, size.height * 0.10f),
                    radius = size.width * 0.85f,
                ),
                radius = size.width * 0.85f,
                center = Offset(size.width * 0.85f, size.height * 0.10f),
            )
            repeat(5) { index ->
                drawCircle(
                    color = Color(0x0DFF7A45),
                    radius = size.width * (0.28f + index * 0.13f),
                    center = Offset(size.width * 0.90f, size.height * 0.08f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = YSpace.gutter),
        ) {
            Spacer(Modifier.height(YSpace.lg))
            Row(verticalAlignment = Alignment.CenterVertically) {
                YMark(modifier = Modifier.size(42.dp))
                Spacer(Modifier.width(YSpace.md))
                Column {
                    Text(
                        text = "YOMI",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 3.sp,
                    )
                    Text(
                        text = "يامي",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.weight(1f))
                YBadge(text = "v0.6", accent = true)
            }

            Spacer(Modifier.height(YSpace.xxl))
            Text(
                text = "Your shelf.",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Your pace.",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(YSpace.sm))
            Text(
                text = "رفّك، على وتيرتك.",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(YSpace.md))
            Text(
                text = "A local-first manga and manhwa reader. Choose the folder you " +
                    "already keep, or start with the short guide inside the app.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(YSpace.xl))
            WelcomeArt()
            Spacer(Modifier.height(YSpace.xl))

            FeatureRow(
                icon = Icons.Rounded.FolderOpen,
                title = "Read files where they are",
                body = "One folder per title; images, CBZ or ZIP inside. Nothing is copied.",
            )
            FeatureRow(
                icon = Icons.Rounded.Bookmark,
                title = "Every page remembered",
                body = "Close the app, come back later, and continue from the same page.",
            )
            FeatureRow(
                icon = Icons.Rounded.Lock,
                title = "Private by construction",
                body = "No account. No network permission in this build. No uploads.",
            )

            Spacer(Modifier.height(YSpace.lg))

            if (report != null) {
                ReportCard(report = report!!)
                Spacer(Modifier.height(YSpace.md))
            }

            if (message != null) {
                Text(
                    text = message.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (report?.titles == 0) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(YRadius.control))
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.08f))
                        .padding(YSpace.md),
                )
                Spacer(Modifier.height(YSpace.md))
            }

            YActionButton(
                label = if (busy == WelcomeBusy.Folder) "Scanning the folder…" else {
                    if (choseFolder) "Choose another folder" else "Choose my manga folder"
                },
                onClick = { chooseFolder.launch(null) },
                icon = Icons.Rounded.FolderOpen,
                modifier = Modifier.fillMaxWidth(),
                enabled = busy == null,
                loading = busy == WelcomeBusy.Folder,
            )
            Spacer(Modifier.height(YSpace.sm))
            YActionButton(
                label = "Open the 12-page guide",
                onClick = startGuide,
                icon = Icons.Rounded.AutoStories,
                style = YActionStyle.Tonal,
                modifier = Modifier.fillMaxWidth(),
                enabled = busy == null,
                loading = busy == WelcomeBusy.Guide,
            )
            Spacer(Modifier.height(YSpace.sm))
            if (report != null && report!!.titles > 0) {
                YActionButton(
                    label = "Enter my library",
                    onClick = ::finish,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = busy == null,
                )
            } else {
                YActionButton(
                    label = "Skip for now",
                    onClick = ::finish,
                    style = YActionStyle.Quiet,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = busy == null,
                )
            }

            Spacer(Modifier.height(YSpace.md))
            Text(
                text = "You can change the folder, re-open the guide, or restore a backup later in More.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(YSpace.xxl))
        }
    }
}

@Composable
private fun WelcomeArt() {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(214.dp)
            .clip(RoundedCornerShape(YRadius.sheet))
            .background(scheme.surfaceVariant)
            .padding(YSpace.md),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRoundRect(
                color = Color(0x22FF7A45),
                topLeft = Offset(size.width * 0.58f, size.height * 0.08f),
                size = Size(size.width * 0.40f, size.width * 0.40f),
                cornerRadius = CornerRadius(size.width * 0.20f),
            )
            val phoneLeft = size.width * 0.58f
            val phoneTop = size.height * 0.16f
            val phoneWidth = size.width * 0.28f
            val phoneHeight = size.height * 0.68f
            drawRoundRect(
                color = Color(0xFF06070A),
                topLeft = Offset(phoneLeft, phoneTop),
                size = Size(phoneWidth, phoneHeight),
                cornerRadius = CornerRadius(phoneWidth * 0.16f),
            )
            drawRoundRect(
                color = Color(0xFFF4F5F7),
                topLeft = Offset(phoneLeft + 6.dp.toPx(), phoneTop + 10.dp.toPx()),
                size = Size(phoneWidth - 12.dp.toPx(), phoneHeight - 20.dp.toPx()),
                cornerRadius = CornerRadius(phoneWidth * 0.11f),
            )
            repeat(3) { index ->
                val top = phoneTop + phoneHeight * (0.14f + index * 0.24f)
                drawRoundRect(
                    color = if (index == 1) Color(0xFFD8D2C5) else Color(0xFFE9EAEE),
                    topLeft = Offset(phoneLeft + 14.dp.toPx(), top),
                    size = Size(phoneWidth - 28.dp.toPx(), phoneHeight * 0.18f),
                    cornerRadius = CornerRadius(5.dp.toPx()),
                )
                drawCircle(
                    color = Color(0xFF0B0C0F),
                    radius = 3.dp.toPx(),
                    center = Offset(phoneLeft + 22.dp.toPx(), top + 10.dp.toPx()),
                )
            }
            drawCircle(
                color = Color(0xFFFF7A45),
                radius = 5.dp.toPx(),
                center = Offset(phoneLeft + phoneWidth - 16.dp.toPx(), phoneTop + phoneHeight - 20.dp.toPx()),
            )

            // A shelf of covers, stacked like the library grid.
            repeat(3) { index ->
                val left = size.width * (0.07f + index * 0.035f)
                val top = size.height * (0.28f + index * 0.10f)
                drawRoundRect(
                    color = listOf(
                        Color(0xFF3A2A22),
                        Color(0xFF29303A),
                        Color(0xFF2F2720),
                    )[index],
                    topLeft = Offset(left, top),
                    size = Size(size.width * 0.30f, size.height * 0.46f),
                    cornerRadius = CornerRadius(10.dp.toPx()),
                )
                drawRoundRect(
                    color = Color(0xFFE9EAEE).copy(alpha = 0.75f),
                    topLeft = Offset(left + 12.dp.toPx(), top + 14.dp.toPx()),
                    size = Size(size.width * 0.22f, size.height * 0.20f),
                    cornerRadius = CornerRadius(4.dp.toPx()),
                )
            }
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = YSpace.xs, bottom = YSpace.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            YBadge(text = "LOCAL · OFFLINE", accent = true)
            Spacer(Modifier.width(YSpace.sm))
            Text(
                text = "one folder = one title",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FeatureRow(icon: ImageVector, title: String, body: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = YSpace.sm),
        horizontalArrangement = Arrangement.spacedBy(YSpace.md),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(YRadius.control))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ReportCard(report: ImportReport) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(YRadius.card))
            .background(scheme.primary.copy(alpha = 0.10f))
            .padding(YSpace.lg),
    ) {
        Text(
            text = if (report.titles > 0) "Your shelf is ready" else "Folder selected",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(YSpace.xs))
        Text(
            text = if (report.titles > 0) {
                "${report.titles} ${if (report.titles == 1) "title" else "titles"} · " +
                    "${report.chapters} ${if (report.chapters == 1) "chapter" else "chapters"} " +
                    "found. Yomi reads them where they are."
            } else {
                "No titles were found yet. You can add files, then scan from Library."
            },
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
        if (report.failures.isNotEmpty()) {
            Spacer(Modifier.height(YSpace.xs))
            Text(
                text = "${report.failures.size} item(s) could not be read. The rest were kept.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.error,
            )
        }
    }
}
