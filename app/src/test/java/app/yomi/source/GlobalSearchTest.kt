package app.yomi.source

import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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

    @Test
    fun `three hundred sources never run above the concurrency limit`() = runBlocking {
        val limit = 8
        val total = 300
        val active = AtomicInteger()
        val peak = AtomicInteger()
        val sources = List(total) { index ->
            object : Source {
                override val id: String = "bulk-$index"
                override val name: String = "Bulk $index"
                override val language: String = "en"

                override suspend fun popular(page: Int): List<SManga> = emptyList()

                override suspend fun search(query: String, page: Int): List<SManga> {
                    val running = active.incrementAndGet()
                    peak.updateAndGet { current -> maxOf(current, running) }
                    try {
                        delay(1)
                    } finally {
                        active.decrementAndGet()
                    }
                    return listOf(SManga("https://bulk/$index", "Bulk $index"))
                }

                override suspend fun chapters(manga: SManga): List<SChapter> = emptyList()

                override suspend fun pages(chapter: SChapter): List<SPage> = emptyList()
            }
        }

        val outcomes = withTimeout(20_000) {
            searchAllSources(
                sources,
                "bulk",
                GlobalSearchLimits(maxConcurrent = limit, timeoutMs = 5_000),
            )
        }

        assertEquals(total, outcomes.size)
        assertEquals(sources.map { it.id }, outcomes.map { it.sourceId })
        assertTrue("peak ${peak.get()} exceeded $limit", peak.get() <= limit)
        assertTrue("sources never ran in parallel", peak.get() >= 2)
        assertEquals(0, active.get())
    }

    @Test
    fun `a slow source times out alone without cancelling the others`() = runBlocking {
        val fast = FakeSource("fast", results = listOf(SManga("https://fast/1", "Fast")))
        val hanging = object : Source {
            override val id: String = "hanging"
            override val name: String = "Hanging"
            override val language: String = "en"

            override suspend fun popular(page: Int): List<SManga> = emptyList()

            override suspend fun search(query: String, page: Int): List<SManga> {
                awaitCancellation()
            }

            override suspend fun chapters(manga: SManga): List<SChapter> = emptyList()

            override suspend fun pages(chapter: SChapter): List<SPage> = emptyList()
        }

        val outcomes = withTimeout(5_000) {
            searchAllSources(
                listOf(hanging, fast),
                "x",
                GlobalSearchLimits(maxConcurrent = 2, timeoutMs = 100),
            )
        }

        assertEquals(listOf("hanging", "fast"), outcomes.map { it.sourceId })
        val timedOut = outcomes[0]
        assertFalse(timedOut.answered)
        assertTrue(timedOut.failure is SourceSearchTimeoutException)
        assertTrue(timedOut.mangas.isEmpty())
        val answered = outcomes[1]
        assertTrue(answered.answered)
        assertEquals(listOf("Fast"), answered.mangas.map { it.title })
    }

    @Test
    fun `a generation token rejects stale results after a newer search begins`() {
        val generation = SearchGeneration()
        val first = generation.begin()

        assertTrue(generation.isCurrent(first))

        val second = generation.begin()

        assertNotEquals(first, second)
        assertFalse(generation.isCurrent(first))
        assertTrue(generation.isCurrent(second))
    }

    @Test
    fun `batched flow delivers ordered outcomes once to a single consumer`() = runBlocking {
        val gates = List(3) { CompletableDeferred<Unit>() }
        val started = AtomicInteger()
        val allStarted = CompletableDeferred<Unit>()
        val sources = gates.mapIndexed { index, gate ->
            object : Source {
                override val id: String = "flow-$index"
                override val name: String = "Flow $index"
                override val language: String = "en"

                override suspend fun popular(page: Int): List<SManga> = emptyList()

                override suspend fun search(query: String, page: Int): List<SManga> {
                    if (started.incrementAndGet() == gates.size) allStarted.complete(Unit)
                    gate.await()
                    return listOf(
                        SManga("", "Drop $index"),
                        SManga("https://flow/$index/b", "B"),
                        SManga("https://flow/$index/a", "A"),
                        SManga("https://flow/$index/b", "B again"),
                    )
                }

                override suspend fun chapters(manga: SManga): List<SChapter> = emptyList()

                override suspend fun pages(chapter: SChapter): List<SPage> = emptyList()
            }
        }

        val inConsumer = AtomicInteger()
        val received = mutableListOf<SourceSearchOutcome>()
        val batches = mutableListOf<List<SourceSearchOutcome>>()
        val job = launch {
            searchAllSourcesFlow(
                sources,
                "x",
                GlobalSearchLimits(maxConcurrent = 3, timeoutMs = 2_000),
            ).collect { batch ->
                // A collector must never be entered by two workers at once.
                assertEquals(1, inConsumer.incrementAndGet())
                batches += batch
                received.addAll(batch)
                inConsumer.decrementAndGet()
            }
        }

        allStarted.await()
        // Finish out of order: the flow still emits in source order.
        gates[2].complete(Unit)
        gates[0].complete(Unit)
        gates[1].complete(Unit)
        withTimeout(5_000) { job.join() }

        assertEquals(sources.map { it.id }, received.map { it.sourceId })
        assertTrue(batches.isNotEmpty())
        assertTrue(batches.all { it.isNotEmpty() })
        assertEquals(received.size, batches.sumOf { it.size })
        assertEquals(0, inConsumer.get())
        assertEquals(
            listOf("B", "A"),
            received.first().mangas.map { it.title },
        )
    }

    @Test
    fun `an extension throwing cancellation is isolated instead of cancelling the search`() = runBlocking {
        val cancelling = object : Source {
            override val id: String = "broken"
            override val name: String = "Broken"
            override val language: String = "en"

            override suspend fun popular(page: Int): List<SManga> = emptyList()

            override suspend fun search(query: String, page: Int): List<SManga> {
                throw CancellationException("extension cancelled its own request")
            }

            override suspend fun chapters(manga: SManga): List<SChapter> = emptyList()

            override suspend fun pages(chapter: SChapter): List<SPage> = emptyList()
        }
        val fast = FakeSource("fast")

        val outcomes = withTimeout(5_000) {
            searchAllSources(
                listOf(cancelling, fast),
                "x",
                GlobalSearchLimits(maxConcurrent = 2, timeoutMs = 2_000),
            )
        }

        assertEquals(listOf("broken", "fast"), outcomes.map { it.sourceId })
        assertTrue(outcomes[0].failure is CancellationException)
        assertFalse(outcomes[0].answered)
        assertTrue(outcomes[1].answered)
        assertEquals(listOf("https://fast/1"), outcomes[1].mangas.map { it.url })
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
