package app.yomi.source

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourcePagingTest {

    @Test
    fun `listing reads the requested popular page and keeps its flag`() = runBlocking {
        val source = FakePagedSource()

        val page = source.listing(query = "", page = 3)

        assertEquals(3, source.lastPopularPage)
        assertEquals("popular-3", page.mangas.single().title)
        assertTrue(page.hasNextPage)
    }

    @Test
    fun `listing sends search text and page to the paged source`() = runBlocking {
        val source = FakePagedSource()

        val page = source.listing(query = "dragon", page = 2)

        assertEquals("dragon" to 2, source.lastSearch)
        assertEquals("dragon", page.mangas.single().title)
        assertFalse(page.hasNextPage)
    }

    @Test
    fun `a legacy source stays a single page`() = runBlocking {
        val source = LegacySource()

        val page = source.listing(query = "moon", page = 4)

        assertEquals(4, source.lastPage)
        assertEquals("moon", page.mangas.single().title)
        assertFalse(page.hasNextPage)
    }

    @Test
    fun `appending pages keeps order and drops repeated titles`() {
        val first = SourceFeed().append(page("a", "b", hasNext = true), requestedPage = 1)
        val second = first.append(page("b", "c", hasNext = false), requestedPage = 2)

        assertEquals(listOf("a", "b", "c"), second.mangas.map { it.title })
        assertEquals(3, second.nextPage)
        assertFalse(second.hasNextPage)
    }

    @Test
    fun `replaying an older page never moves the next page backwards`() {
        val loaded = SourceFeed().append(page("a", hasNext = true), requestedPage = 3)
        val replay = loaded.append(page("a", hasNext = true), requestedPage = 2)

        assertEquals(4, replay.nextPage)
        assertEquals(1, replay.mangas.size)
    }

    private fun page(vararg titles: String, hasNext: Boolean): SMangaPage =
        SMangaPage(titles.map { SManga(url = "https://site/$it", title = it) }, hasNext)

    private class FakePagedSource : PagedSource {
        override val id: String = "fake-paged"
        override val name: String = "Fake paged"
        override val language: String = "en"

        var lastPopularPage: Int? = null
            private set
        var lastSearch: Pair<String, Int>? = null
            private set

        override suspend fun popularPage(page: Int): SMangaPage {
            lastPopularPage = page
            return SMangaPage(
                listOf(SManga("https://site/popular-$page", "popular-$page")),
                hasNextPage = true,
            )
        }

        override suspend fun searchPage(query: String, page: Int): SMangaPage {
            lastSearch = query to page
            return SMangaPage(
                listOf(SManga("https://site/$query", query)),
                hasNextPage = false,
            )
        }

        override suspend fun chapters(manga: SManga): List<SChapter> = emptyList()

        override suspend fun pages(chapter: SChapter): List<SPage> = emptyList()
    }

    private class LegacySource : Source {
        override val id: String = "legacy"
        override val name: String = "Legacy"
        override val language: String = "en"

        var lastPage: Int? = null
            private set

        override suspend fun popular(page: Int): List<SManga> {
            lastPage = page
            return listOf(SManga("https://site/popular", "popular"))
        }

        override suspend fun search(query: String, page: Int): List<SManga> {
            lastPage = page
            return listOf(SManga("https://site/$query", query))
        }

        override suspend fun chapters(manga: SManga): List<SChapter> = emptyList()

        override suspend fun pages(chapter: SChapter): List<SPage> = emptyList()
    }
}
