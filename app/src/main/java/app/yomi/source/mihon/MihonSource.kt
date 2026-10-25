package app.yomi.source.mihon

import app.yomi.source.SChapter
import app.yomi.source.SManga
import app.yomi.source.SPage
import app.yomi.source.Source
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.online.HttpSource

/**
 * The only bridge between a loaded extension and Yomi.
 *
 * Everything crossing this class is translated: extension models become Yomi's
 * wire models, and extension ids become `mihon:<numeric id>`. The numeric part
 * is the id the extension catalogue itself uses, so a future library import can
 * map the same source without guessing by name. No extension object escapes
 * above this line and nothing here is stored in Room except plain strings.
 */
class MihonSource(private val extension: eu.kanade.tachiyomi.source.Source) : Source {

    override val id: String = "$PREFIX${extension.id}"

    override val name: String = extension.name

    override val language: String =
        (extension as? CatalogueSource)?.lang ?: "all"

    init {
        // Covers on the same host as the catalogue need the source's headers
        // too, including when they are redrawn from a library row after restart.
        val headers = extensionHeaders()
        if (headers.isNotEmpty()) {
            (extension as? HttpSource)?.baseUrl?.let { RemoteImageHeaders.rememberHost(it, headers) }
        }
    }

    override suspend fun popular(page: Int): List<SManga> =
        extension.getPopularManga(page).mangas.map { it.toYomi() }

    override suspend fun search(query: String, page: Int): List<SManga> =
        extension.getSearchManga(page, query, eu.kanade.tachiyomi.source.model.FilterList())
            .mangas
            .map { it.toYomi() }

    override suspend fun details(manga: SManga): SManga {
        val remote = manga.toRemote()
        val update = extension.getMangaUpdate(
            manga = remote,
            chapters = emptyList(),
            fetchDetails = true,
            fetchChapters = false,
        )
        return update.manga.toYomi()
    }

    override suspend fun chapters(manga: SManga): List<SChapter> {
        val update = extension.getMangaUpdate(
            manga = manga.toRemote(),
            chapters = emptyList(),
            fetchDetails = false,
            fetchChapters = true,
        )
        return update.chapters.map { chapter ->
            SChapter(
                url = chapter.url,
                name = chapter.name.ifBlank { "Chapter ${chapter.chapter_number}" },
                number = chapter.chapter_number,
                uploadedAt = chapter.date_upload,
            )
        }
    }

    override suspend fun pages(chapter: SChapter): List<SPage> {
        val remote = eu.kanade.tachiyomi.source.model.SChapter.create().apply {
            url = chapter.url
            name = chapter.name
            chapter_number = chapter.number
            date_upload = chapter.uploadedAt
        }
        val http = extension as? HttpSource
        return extension.getPageList(remote).map { page ->
            if (http != null) {
                runCatching { http.imageRequestFor(page) }.getOrNull()?.let { request ->
                    RemoteImageHeaders.remember(
                        request.url.toString(),
                        request.headers.toMap(),
                    )
                }
            }
            SPage(
                index = page.index,
                url = page.imageUrl ?: page.url,
            )
        }
    }

    private fun eu.kanade.tachiyomi.source.model.SManga.toYomi(): SManga {
        val cover = thumbnail_url
        val headers = extensionHeaders()
        if (cover != null && headers.isNotEmpty()) {
            RemoteImageHeaders.remember(cover, headers)
        }
        return SManga(
            url = url,
            title = title,
            author = author ?: artist,
            description = description,
            coverUrl = cover,
        )
    }

    private fun SManga.toRemote(): eu.kanade.tachiyomi.source.model.SManga =
        eu.kanade.tachiyomi.source.model.SManga.create().apply {
            url = this@toRemote.url
            title = this@toRemote.title
            thumbnail_url = this@toRemote.coverUrl
            author = this@toRemote.author
            artist = this@toRemote.author
            description = this@toRemote.description
            initialized = true
        }

    private fun extensionHeaders(): Map<String, String> {
        val source = extension as? HttpSource ?: return emptyMap()
        return runCatching { source.headers.toMap() }.getOrDefault(emptyMap())
    }

    private fun okhttp3.Headers.toMap(): Map<String, String> =
        buildMap {
            for (index in 0 until this@toMap.size) {
                put(this@toMap.name(index), this@toMap.value(index))
            }
        }

    companion object {
        /** Prefix keeps extension ids apart from Yomi's own source keys. */
        const val PREFIX = "mihon:"

        fun isMihon(sourceId: String): Boolean = sourceId.startsWith(PREFIX)
    }
}
