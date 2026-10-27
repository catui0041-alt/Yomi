package app.yomi.download

import app.yomi.data.ChapterEntity
import app.yomi.data.MangaEntity
import app.yomi.source.SChapter
import app.yomi.source.SourceRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Joins the source layer to the download engine: asks for the page list, then
 * hands the URLs to [DownloadEngine].
 *
 * The page list is fetched here and not passed in, because it is the one part of
 * a download that needs the network before a single byte is stored, and the
 * failure it produces ("this source is gone") has to be reported as itself
 * rather than as a page error.
 */
class DownloadCoordinator(
    private val sources: () -> SourceRegistry,
    private val engine: DownloadEngine,
) : ChapterDownloader {

    override suspend fun download(
        manga: MangaEntity,
        chapter: ChapterEntity,
        // No default here: Kotlin forbids an override from re-declaring one, and
        // every caller reaches this through ChapterDownloader anyway.
        onProgress: (stored: Int, total: Int) -> Unit,
    ): DownloadResult {
        val source = sources().byId(manga.sourceId)
            ?: return DownloadResult.Partial(0, 0, "source not installed: ${manga.sourceId}")

        val pages = try {
            withContext(Dispatchers.IO) {
                source.pages(
                    SChapter(
                        url = chapter.url,
                        name = chapter.name,
                        number = chapter.number,
                        uploadedAt = chapter.uploadedAt,
                    ),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            return DownloadResult.Partial(0, 0, error.message ?: "page list failed")
        }

        return engine.runChapter(
            mangaId = manga.id,
            chapterUrl = chapter.url,
            pageUrls = pages.map { it.url },
            onProgress = onProgress,
        )
    }
}
