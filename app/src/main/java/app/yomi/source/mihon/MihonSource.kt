package app.yomi.source.mihon

import app.yomi.source.PagedSource
import app.yomi.source.SChapter
import app.yomi.source.SManga
import app.yomi.source.SMangaPage
import app.yomi.source.SPage
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.online.HttpSource
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * The only bridge between a loaded extension and Yomi.
 *
 * Everything crossing this class is translated: extension models become Yomi's
 * wire models, and extension ids become `mihon:<numeric id>`. The numeric part
 * is the id the extension catalogue itself uses, so a future library import can
 * map the same source without guessing by name. No extension object escapes
 * above this line and nothing here is stored in Room except plain strings.
 */
class MihonSource(private val extension: eu.kanade.tachiyomi.source.Source) : PagedSource {

    override val id: String = "$PREFIX${extension.id}"

    override val name: String = extension.name

    override val language: String =
        (extension as? CatalogueSource)?.lang ?: "all"

    init {
        // Covers on the same host as the catalogue need the source's headers
        // and, when the source has already signed in, its session cookies.
        val http = extension as? HttpSource
        if (http != null) {
            val headers = extensionHeaders(http.baseUrl)
            if (headers.isNotEmpty()) {
                RemoteImageHeaders.rememberHost(http.baseUrl, headers)
            }
        }
    }

    override suspend fun popularPage(page: Int): SMangaPage =
        extension.getPopularManga(page).toYomiPage()

    override suspend fun searchPage(query: String, page: Int): SMangaPage =
        extension.getSearchManga(page, query, eu.kanade.tachiyomi.source.model.FilterList())
            .toYomiPage()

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
            // TachiyomiX 1.6 does not require getPageList() to resolve the final
            // image URL. Some sources leave imageUrl empty and expect the host
            // to call getImageUrl(), which may itself perform a request.
            val imageUrl = page.imageUrl?.takeIf { it.isNotBlank() }
                ?: http?.let { source ->
                    runCatching { source.getImageUrl(page) }.getOrNull()
                }?.takeIf { it.isNotBlank() }
                ?: page.url
            if (page.imageUrl.isNullOrBlank()) page.imageUrl = imageUrl

            if (http != null) {
                val request = runCatching { http.imageRequestFor(page) }.getOrNull()
                val requestUrl = request?.url?.toString() ?: imageUrl
                val headers = request?.headers?.toMap()?.toMutableMap()
                    ?: extensionHeaders(requestUrl).toMutableMap()
                if (headers.keys.none { it.equals("Cookie", true) }) {
                    cookieHeader(http, requestUrl)?.let { headers["Cookie"] = it }
                }
                if (headers.isNotEmpty()) {
                    // The reader asks by the page URL, while a source may sign
                    // its image request with a different CDN URL. Remember both.
                    RemoteImageHeaders.remember(imageUrl, headers)
                    if (requestUrl != imageUrl) RemoteImageHeaders.remember(requestUrl, headers)
                }
            }

            SPage(
                index = page.index,
                url = imageUrl,
            )
        }
    }

    /**
     * Keeps the extension's own end-of-catalogue flag. Dropping it forced the
     * browse screen to guess, and a guess either hides real pages or asks for
     * pages that do not exist.
     */
    private fun eu.kanade.tachiyomi.source.model.MangasPage.toYomiPage(): SMangaPage =
        SMangaPage(
            mangas = mangas.map { it.toYomi() },
            hasNextPage = hasNextPage,
        )

    private fun eu.kanade.tachiyomi.source.model.SManga.toYomi(): SManga {
        val cover = thumbnail_url
        val headers = extensionHeaders(cover)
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

    private fun extensionHeaders(url: String? = null): Map<String, String> {
        val source = extension as? HttpSource ?: return emptyMap()
        val headers = runCatching { source.headers.toMap() }
            .getOrDefault(emptyMap())
            .toMutableMap()
        if (url != null && headers.keys.none { it.equals("Cookie", true) }) {
            cookieHeader(source, url)?.let { headers["Cookie"] = it }
        }
        return headers
    }

    /**
     * Coil uses its own HTTP client. Replaying the source's Cookie header is
     * what lets a signed-in extension serve a chapter image after the listing
     * that created the session. Cookies stay process-local, like the jar they
     * are read from; a restart re-authenticates through the source itself.
     */
    private fun cookieHeader(source: HttpSource, url: String): String? {
        val parsed = url.toHttpUrlOrNull() ?: return null
        return runCatching {
            source.client.cookieJar.loadForRequest(parsed)
                .takeIf { it.isNotEmpty() }
                // Cookie.toString() is not a wire format; build name=value only.
                ?.joinToString("; ") { "${it.name}=${it.value}" }
        }.getOrNull()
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
