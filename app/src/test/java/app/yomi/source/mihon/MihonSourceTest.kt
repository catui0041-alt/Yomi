package app.yomi.source.mihon

import app.yomi.source.SManga as YomiManga
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source as RemoteSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga as RemoteManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.online.HttpSource
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MihonSourceTest {

    private val remote = FakeSource()
    private val source = MihonSource(remote)

    @Before
    fun clearImageHeaderCache() {
        RemoteImageHeaders.clear()
    }

    @Test
    fun idKeepsTheExtensionNumericIdentity() {
        assertEquals("mihon:42", source.id)
        assertEquals("Fake source", source.name)
        assertEquals("en", source.language)
        assertEquals(true, MihonSource.isMihon(source.id))
        assertEquals(false, MihonSource.isMihon("local"))
    }

    @Test
    fun popularListingIsTranslated() = runBlocking {
        val titles = source.popular()

        assertEquals(1, titles.size)
        assertEquals("One", titles.single().title)
        assertEquals("https://site/one", titles.single().url)
        assertEquals("https://site/one.jpg", titles.single().coverUrl)
        assertEquals("Someone", titles.single().author)
    }

    @Test
    fun listingKeepsTheExtensionNextPageFlag() = runBlocking {
        val paged = FakeSource(hasNext = true)

        val page = MihonSource(paged).popularPage(page = 3)

        assertEquals(3, paged.lastPopularPage)
        assertEquals("One", page.mangas.single().title)
        assertTrue(page.hasNextPage)
    }

    @Test
    fun searchPassesTheQueryThrough() = runBlocking {
        val titles = source.search("dragon")

        assertEquals("Dragon", titles.single().title)
        assertEquals("dragon", remote.lastQuery)
    }

    @Test
    fun detailsAndChaptersUseTheUpdateContract() = runBlocking {
        val seeded = YomiManga(url = "https://site/one", title = "One")

        val detailed = source.details(seeded)
        val chapters = source.chapters(seeded)

        assertEquals("A detailed description", detailed.description)
        assertEquals(1, chapters.size)
        assertEquals("Chapter 1", chapters.single().name)
        assertEquals(1f, chapters.single().number, 0.001f)
        assertEquals(1_700_000_000_000L, chapters.single().uploadedAt)
    }

    @Test
    fun pagesPreferTheResolvedImageUrl() = runBlocking {
        val chapter = app.yomi.source.SChapter(
            url = "https://site/one/1",
            name = "Chapter 1",
            number = 1f,
        )

        val pages = source.pages(chapter)

        assertEquals(2, pages.size)
        assertEquals(0, pages[0].index)
        assertEquals("https://cdn/one.jpg", pages[0].url)
        assertEquals("https://site/one/2", pages[1].url)
    }

    @Test
    fun pagesResolveMissingImageUrlAndCarrySessionCookies() = runBlocking {
        val session = CookieSource()
        val pages = MihonSource(session).pages(
            app.yomi.source.SChapter(
                url = "https://site/ch/1",
                name = "Chapter 1",
                number = 1f,
            ),
        )

        assertEquals("https://cdn.example/one.jpg", pages.single().url)
        val headers = RemoteImageHeaders.forUrl("https://cdn.example/one.jpg")
        assertEquals("session=abc", headers["Cookie"])
        assertEquals("https://site/ch/1", headers["Referer"])
    }

    @Test(expected = IOException::class)
    fun sourceFailureIsNotSwallowed(): Unit = runBlocking {
        val broken = MihonSource(FakeSource(fail = true))
        broken.popular()
    }

    @Test
    fun sourcesWithoutALanguageReportAll() {
        val plain = object : RemoteSource {
            override val id: Long = 7
            override val name: String = "Plain"
            override val supportsLatest: Boolean = false

            override suspend fun getPopularManga(page: Int) = MangasPage(emptyList(), false)

            override suspend fun getLatestUpdates(page: Int) = MangasPage(emptyList(), false)

            override suspend fun getSearchManga(page: Int, query: String, filters: FilterList) =
                MangasPage(emptyList(), false)

            override suspend fun getMangaUpdate(
                manga: RemoteManga,
                chapters: List<SChapter>,
                fetchDetails: Boolean,
                fetchChapters: Boolean,
            ) = SMangaUpdate(manga, emptyList())

            override suspend fun getPageList(chapter: SChapter) = emptyList<Page>()
        }

        assertEquals("all", MihonSource(plain).language)
    }

    /**
     * A source that leaves imageUrl empty, resolves it in getImageUrl, and
     * signs the final request with a session cookie. This is the exact shape
     * that used to make Coil fetch an unprotected image URL.
     */
    private class CookieSource : HttpSource() {
        override val baseUrl: String = "https://site"
        override val name: String = "Cookie source"
        override val lang: String = "en"

        override val client: OkHttpClient = OkHttpClient.Builder()
            .cookieJar(
                object : CookieJar {
                    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit

                    override fun loadForRequest(url: HttpUrl): List<Cookie> = listOf(
                        Cookie.Builder()
                            .domain("cdn.example")
                            .name("session")
                            .value("abc")
                            .path("/")
                            .build(),
                    )
                },
            )
            .build()

        override suspend fun getPageList(chapter: SChapter): List<Page> = listOf(
            Page(index = 0, url = "https://site/ch/1"),
        )

        override suspend fun getImageUrl(page: Page): String = "https://cdn.example/one.jpg"

        override fun imageRequest(page: Page): Request = Request.Builder()
            .url(requireNotNull(page.imageUrl))
            .header("Referer", "https://site/ch/1")
            .build()
    }

    private class FakeSource(
        private val fail: Boolean = false,
        private val hasNext: Boolean = false,
    ) : CatalogueSource {
        override val id: Long = 42
        override val name: String = "Fake source"
        override val lang: String = "en"
        override val supportsLatest: Boolean = false

        var lastQuery: String? = null
            private set
        var lastPopularPage: Int? = null
            private set

        override suspend fun getPopularManga(page: Int): MangasPage {
            if (fail) throw IOException("network down")
            lastPopularPage = page
            return MangasPage(
                listOf(
                    RemoteManga.create().apply {
                        url = "https://site/one"
                        title = "One"
                        thumbnail_url = "https://site/one.jpg"
                        author = "Someone"
                    },
                ),
                hasNextPage = hasNext,
            )
        }

        override suspend fun getLatestUpdates(page: Int): MangasPage =
            throw UnsupportedOperationException("not used")

        override suspend fun getSearchManga(
            page: Int,
            query: String,
            filters: FilterList,
        ): MangasPage {
            lastQuery = query
            return MangasPage(
                listOf(
                    RemoteManga.create().apply {
                        url = "https://site/$query"
                        title = query.replaceFirstChar { it.uppercase() }
                    },
                ),
                hasNextPage = false,
            )
        }

        override suspend fun getMangaUpdate(
            manga: RemoteManga,
            chapters: List<SChapter>,
            fetchDetails: Boolean,
            fetchChapters: Boolean,
        ): SMangaUpdate {
            if (fetchDetails) {
                manga.apply {
                    title = "One"
                    description = "A detailed description"
                }
                return SMangaUpdate(manga, emptyList())
            }
            if (fetchChapters) {
                return SMangaUpdate(
                    manga,
                    listOf(
                        SChapter.create().apply {
                            url = "https://site/one/1"
                            name = "Chapter 1"
                            chapter_number = 1f
                            date_upload = 1_700_000_000_000L
                        },
                    ),
                )
            }
            return SMangaUpdate(manga, emptyList())
        }

        override suspend fun getPageList(chapter: SChapter): List<Page> = listOf(
            Page(index = 0, url = "https://site/one/1", imageUrl = "https://cdn/one.jpg"),
            Page(index = 1, url = "https://site/one/2"),
        )
    }
}
