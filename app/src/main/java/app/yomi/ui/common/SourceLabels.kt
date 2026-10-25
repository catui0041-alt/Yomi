package app.yomi.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.yomi.R
import app.yomi.source.demo.DemoSource
import app.yomi.source.local.LocalSource
import app.yomi.source.mihon.MihonSource

/**
 * The visible name of a source. Source ids are stable technical keys; the two
 * built-in sources get translated labels, and any future external source keeps
 * the name it ships with instead of inventing a translation for it.
 */
@Composable
fun sourceLabel(sourceId: String, fallback: String): String = when (sourceId) {
    LocalSource.ID -> stringResource(R.string.source_local)
    DemoSource.ID -> stringResource(R.string.source_guide)
    else -> fallback
}

/** A source badge for the two sources that exist in 0.6.0; never a promise. */
@Composable
fun sourceBadge(sourceId: String): String = when {
    MihonSource.isMihon(sourceId) -> stringResource(R.string.badge_remote)
    sourceId == DemoSource.ID -> stringResource(R.string.badge_guide)
    else -> stringResource(R.string.badge_local)
}
