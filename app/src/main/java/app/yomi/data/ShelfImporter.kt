package app.yomi.data

import app.yomi.source.SManga
import app.yomi.source.Source
import app.yomi.source.mangaId

/** What one shelf scan produced. Reported to the user verbatim — never rounded up. */
data class ImportReport(
    val titles: Int,
    val chapters: Int,
    val failures: List<String>,
)

/**
 * Moves titles from a [LocalSource] shelf into the database.
 *
 * Kept out of the repository because the repository must not know what a source
 * is; and kept out of the UI because a screen that owns an import loop cannot be
 * cancelled or tested.
 */
class ShelfImporter(
    private val source: Source,
    private val library: LibraryRepository,
) {

    /** Adds every folder on the shelf to the library and refreshes its chapters. */
    suspend fun importAll(): ImportReport {
        val failures = mutableListOf<String>()
        var chapters = 0
        var titles = 0

        val found = runCatching { source.popular() }
            .getOrElse {
                return ImportReport(0, 0, listOf("Shelf unreadable: ${it.message ?: it::class.simpleName}"))
            }

        for (manga in found) {
            val result = runCatching { save(manga, inLibrary = true) }
            if (result.isFailure) {
                failures += "${manga.title}: ${result.exceptionOrNull()?.message}"
                continue
            }
            titles++
            chapters += result.getOrThrow().second
        }
        return ImportReport(titles, chapters, failures)
    }

    /** Saves one title (and its chapters) and returns its row id plus chapter count. */
    suspend fun save(manga: SManga, inLibrary: Boolean): Pair<Long, Int> {
        // A SAF listing is cheap and has no cover; details fills it once, here,
        // instead of issuing a query for every row the user scrolls past.
        val detailed = source.details(manga)
        val id = mangaId(source.id, detailed.url)
        library.saveManga(
            MangaEntity(
                id = id,
                sourceId = source.id,
                url = detailed.url,
                title = detailed.title,
                coverUrl = detailed.coverUrl,
                author = detailed.author,
                description = detailed.description,
                inLibrary = inLibrary,
            ),
        )
        if (inLibrary) library.setInLibrary(id, true)

        val chapters = source.chapters(detailed).map {
            ChapterEntity(
                mangaId = id,
                url = it.url,
                name = it.name,
                number = it.number,
                uploadedAt = it.uploadedAt,
            )
        }
        library.saveChapters(chapters)
        return id to chapters.size
    }

}
