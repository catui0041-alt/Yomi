package app.yomi.source

import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobalSearchTest {

    @Test
    fun `a blank query never touches a source`() = runBlocking {
        val source = FakeSource("one")

        val outcomes = searchAllSources(listOf(source), "   ")

        assertTrue(outcomes.isEmpty())
        assertEquals(0, source.calls.get())
    }

    @Test
    fun `every source is asked once with the trimmed query`() = runBlocking {
        val first = FakeSource("first")
        val second = FakeSource("second")

        val outcomes = searchAllSources(listOf(first, second), "  dragon  ")

        assertEquals(listOf("dragon", "dragon"), listOf(first.lastQuery, second.lastQuery))
        assertEquals(listOf("first", "second"), outcomes.map { it.sourceId })
        assertEquals(1, first.calls.get())
        assertEquals(1, second.calls.get())
    }

    @Test
    fun `repeated and unusable urls are dropped without reordering`() = runBlocking {
        val source = FakeSource(
            "one",
            results = listOf(
                SManga("https://site/b", "B"),
                SManga("https://site/a", "A"),
                SManga("https://site/b", "B again"),
                SManga("", "No address"),
                SManga("https://site/c", "C"),
            ),
        )

        val mangas = searchAllSources(listOf(source), "x").single().mangas

        assertEquals(listOf("B", "A", "C"), mangas.map { it.title })
    }

    @Test
    fun `one failing source does not hide the others`() = runBlocking {
        val good = FakeSource("good", results = listOf(SManga("https://good/1", "Found")))
        val bad = FakeSource("bad", failure = IOException("offline"))

        val outcomes = searchAllSources(listOf(good, bad), "x")

        assertEquals(listOf("good", "bad"), outcomes.map { it.sourceId })
        assertEquals(listOf("Found"), outcomes[0].mangas.map { it.title })
        assertTrue(outcomes[0].answered)
        assertNotNull(outcomes[1].failure)
        assertFalse(outcomes[1].answered)
        assertTrue(outcomes[1].mangas.isEmpty())
    }

    @Test
    fun `cancellation is rethrown instead of being reported as a source failure`() {
        val source = FakeSource("cancelled", failure = CancellationException("stop"))

        assertThrows(CancellationException::class.java) {
            runBlocking { searchAllSources(listOf(source), "x") }
        }
    }

    @Test
    fun `sources are searched in parallel, not one after another`() = runBlocking {
        val started = AtomicInteger()
        val bothStarted = CompletableDeferred<Unit>()

        fun gated(id: String) = object : Source {
            override val id: String = id
            override val name: String = id
            override val language: String = "en"

            override suspend fun popular(page: Int): List<SManga> = emptyList()

            override suspend fun search(query: String, page: Int): List<SManga> {
                if (started.incrementAndGet() == 2) bothStarted.complete(Unit)
                // A sequential caller deadlocks here until the timeout: the
                // first source cannot finish before the second one starts.
                withTimeout(3_000) { bothStarted.await() }
                return listOf(SManga("https://$id/1", id))
            }

            override suspend fun chapters(manga: SManga): List<SChapter> = emptyList()

            override suspend fun pages(chapter: SChapter): List<SPage> = emptyList()
        }

        val outcomes = withTimeout(3_000) {
            searchAllSources(listOf(gated("a"), gated("b")), "x")
        }

        assertEquals(2, started.get())
        assertEquals(listOf("a", "b"), outcomes.map { it.sourceId })
    }

    private class FakeSource(
        id: String,
        private val results: List<SManga> = listOf(SManga("https://$id/1", id)),
        private val failure: Throwable? = null,
    ) : Source {
        override val id: String = id
        override val name: String = "Source $id"
        override val language: String = "en"

        val calls = AtomicInteger()
        var lastQuery: String? = null
            private set

        override suspend fun popular(page: Int): List<SManga> = emptyList()

        override suspend fun search(query: String, page: Int): List<SManga> {
            calls.incrementAndGet()
            lastQuery = query
            failure?.let { throw it }
            return results
        }

        override suspend fun chapters(manga: SManga): List<SChapter> = emptyList()

        override suspend fun pages(chapter: SChapter): List<SPage> = emptyList()
    }
}
