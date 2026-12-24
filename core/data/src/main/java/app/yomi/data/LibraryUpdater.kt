package app.yomi.data

import app.yomi.source.SManga
import app.yomi.source.SourceRegistry

/**
 * One source round-trip for a title, shared by the shelf and the updates page.
 *
 * The screen owns wording and progress text; this owns the rule that a refresh
 * only counts chapters the shelf has never stored and always saves through the
 * repository, which preserves reading progress, page counts and reading time.
 */
class LibraryUpdater(
    private val sources: SourceRegistry,
    private val library: LibraryRepository,
) {

    /** Returns the number of chapters that arrived since the last check. */
    suspend fun check(manga: MangaEntity): Int {
        val source = sources.byId(manga.sourceId)
            ?: error("source not installed: ${manga.sourceId}")
        val fresh = source.chapters(
            SManga(
                url = manga.url,
                title = manga.title,
                author = manga.author,
                description = manga.description,
                coverUrl = manga.coverUrl,
            ),
        )
        val existing = library.chapters(manga.id)
        val arrived = newChapterUrls(existing, fresh)
        library.saveChapters(
            fresh.map { chapter ->
                ChapterEntity(
                    mangaId = manga.id,
                    url = chapter.url,
                    name = chapter.name,
                    number = chapter.number,
                    uploadedAt = chapter.uploadedAt,
                )
            },
        )
        return arrived.size
    }
}
