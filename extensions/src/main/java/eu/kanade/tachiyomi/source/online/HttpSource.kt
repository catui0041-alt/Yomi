package eu.kanade.tachiyomi.source.online

import app.yomi.extensions.MihonHost
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import java.security.MessageDigest

/**
 * Host implementation of the TachiyomiX 1.6 HttpSource contract.
 *
 * `headers` must stay a lazy-backed property. The pinned extensions reflectively
 * overwrite the `headers$delegate` field during construction; changing it to a
 * plain getter breaks every sample with a NoSuchFieldException.
 */
abstract class HttpSource : CatalogueSource {
    abstract val baseUrl: String

    open val versionId: Int = 1

    override val id: Long by lazy { generateId(name, lang, versionId) }

    val headers: Headers by lazy { headersBuilder().build() }

    protected open val network: NetworkHelper
        get() = MihonHost.network

    open val client: OkHttpClient
        get() = network.client

    override val supportsLatest: Boolean
        get() = true

    protected open fun headersBuilder(): Headers.Builder =
        Headers.Builder().add("User-Agent", network.defaultUserAgentProvider())

    override fun getFilterList(): FilterList = FilterList()

    override suspend fun getPopularManga(page: Int): MangasPage =
        throw UnsupportedOperationException("Popular listing is not implemented by $name")

    override suspend fun getLatestUpdates(page: Int): MangasPage =
        throw UnsupportedOperationException("Latest listing is not implemented by $name")

    override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage =
        throw UnsupportedOperationException("Search is not implemented by $name")

    override suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter>,
        fetchDetails: Boolean,
        fetchChapters: Boolean,
    ): SMangaUpdate = throw UnsupportedOperationException("Manga updates are not implemented by $name")

    override suspend fun getPageList(chapter: SChapter): List<Page> =
        throw UnsupportedOperationException("Page lists are not implemented by $name")

    open suspend fun getImageUrl(page: Page): String =
        page.imageUrl ?: page.url.ifEmpty { throw IllegalArgumentException("Page has no URL") }

    /** Public bridge for the harness; dispatches to a source's protected override. */
    fun imageRequestFor(page: Page): Request = imageRequest(page)

    protected open fun imageRequest(page: Page): Request =
        Request.Builder()
            .url(page.imageUrl ?: page.url)
            .headers(headers)
            .build()

    open fun getHomeUrl(): String = baseUrl

    open fun getMangaUrl(manga: SManga): String = baseUrl + manga.url

    open fun getChapterUrl(chapter: SChapter): String = baseUrl + chapter.url

    fun SChapter.setUrlWithoutDomain(url: String) {
        this.url = getUrlWithoutDomain(url)
    }

    fun SManga.setUrlWithoutDomain(url: String) {
        this.url = getUrlWithoutDomain(url)
    }

    private fun getUrlWithoutDomain(orig: String): String =
        if (orig.startsWith(baseUrl)) orig.substring(baseUrl.length) else orig

    @Suppress("MemberVisibilityCanBePrivate")
    protected fun generateId(name: String, lang: String, versionId: Int): Long {
        val key = "${name.lowercase()}/$lang/$versionId"
        val bytes = MessageDigest.getInstance("MD5").digest(key.toByteArray())
        var id = 0L
        for (i in 0..7) {
            id = id or ((bytes[i].toLong() and 0xff) shl (8 * (7 - i)))
        }
        return id and Long.MAX_VALUE
    }

    override fun toString(): String = "$name (${lang.uppercase()})"
}
