package app.yomi.ui.common

import app.yomi.Graph
import app.yomi.data.ShelfImporter
import app.yomi.data.resumeChapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The result of adding the built-in guide: where to go, and what to open. */
data class GuideDestination(val mangaId: Long, val chapterUrl: String)

/**
 * Adds or refreshes the built-in guide and returns where the reader should land.
 * Safe to call again: the importer merges, and the returned chapter follows the
 * saved position instead of resetting someone who is halfway through.
 */
suspend fun openGuide(): GuideDestination = withContext(Dispatchers.IO) {
    val source = Graph.demo()
    val manga = source.guide()
    val (id, _) = ShelfImporter(source, Graph.library).save(manga, inLibrary = true)
    val opening = resumeChapter(Graph.library.chapters(id))?.url
        ?: source.openingChapter().url
    GuideDestination(id, opening)
}
