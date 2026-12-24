package app.yomi.download

import app.yomi.data.ChapterEntity
import app.yomi.data.MangaEntity
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DownloadManagerTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val manga = MangaEntity(
        id = 7L,
        sourceId = "mihon:1",
        url = "/title",
        title = "Title",
        coverUrl = null,
        author = null,
        description = null,
    )

    private fun chapters(count: Int) = (1..count).map { number ->
        ChapterEntity(
            mangaId = manga.id,
            url = "/chapter/$number",
            name = "Chapter $number",
            number = number.toFloat(),
        )
    }

    private class Recorder(
        private val gate: CompletableDeferred<Unit>? = null,
        private val result: DownloadResult = DownloadResult.Stored(1),
    ) : ChapterDownloader {
        // Written by the manager's dispatcher, read by the test thread. A plain
        // list makes that a data race; this one is a List, so assertEquals still
        // compares elements the way the assertions below expect.
        val started: MutableList<String> = CopyOnWriteArrayList()

        override suspend fun download(
            manga: MangaEntity,
            chapter: ChapterEntity,
            onProgress: (Int, Int) -> Unit,
        ): DownloadResult {
            started += chapter.url
            gate?.await()
            return result
        }
    }

    /**
     * pump() publishes `active` and only then launches the coroutine that reaches
     * the source, so "the queue says it is running" and "the source was asked" are
     * two different instants. Any assertion about what the source saw waits here,
     * on the source's own record, instead of on the queue's word.
     *
     * Bounded by a timeout rather than unbounded polling: a manager that never
     * starts the work fails the test instead of hanging it.
     */
    private suspend fun Recorder.awaitStarted(count: Int) = withTimeout(5_000) {
        while (started.size < count) delay(10)
    }

    private fun manager(downloader: ChapterDownloader, file: File) = DownloadManager(
        downloader = downloader,
        queueFile = file,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    private suspend fun DownloadManager.awaitIdle() {
        withTimeout(5_000) { state.first { it.isIdle } }
    }

    @Test
    fun `a queued chapter is fetched and leaves the queue`() = runBlocking {
        val recorder = Recorder()
        val queue = manager(recorder, File(temporary.root, "queue.txt"))

        queue.enqueue(manga, chapters(1))
        queue.awaitIdle()

        assertEquals(listOf("/chapter/1"), recorder.started)
        assertTrue(queue.state.value.pending.isEmpty())
        assertTrue(queue.state.value.failures.isEmpty())
    }

    @Test
    fun `no more than the budget runs at once and the rest wait`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val recorder = Recorder(gate = gate)
        val queue = manager(recorder, File(temporary.root, "queue.txt"))

        queue.enqueue(manga, chapters(4))
        // Waiting for the queue to say "two running" is waiting for the state
        // published *before* the coroutines reach the source; asserting on
        // `started` right then loses the race on a loaded runner.
        recorder.awaitStarted(DownloadBudget.CONCURRENCY)

        assertEquals(DownloadBudget.CONCURRENCY, recorder.started.size)
        // The gate keeps them running, so started == budget implies active ==
        // budget (budget caps it) and pending == the rest.
        assertEquals(DownloadBudget.CONCURRENCY, queue.state.value.active.size)
        assertEquals(2, queue.state.value.pending.size)

        gate.complete(Unit)
        queue.awaitIdle()
        assertEquals(4, recorder.started.size)
    }

    @Test
    fun `a failure is reported against the chapter it belongs to`() = runBlocking {
        val recorder = Recorder(result = DownloadResult.Partial(0, 3, "HTTP 500"))
        val queue = manager(recorder, File(temporary.root, "queue.txt"))

        queue.enqueue(manga, chapters(1))
        queue.awaitIdle()

        val key = downloadKey(manga.id, "/chapter/1")
        assertEquals("HTTP 500", queue.state.value.failures[key])
    }

    @Test
    fun `a full disk is reported with a stable reason`() = runBlocking {
        val recorder = Recorder(result = DownloadResult.NoSpace(0, 3))
        val queue = manager(recorder, File(temporary.root, "queue.txt"))

        queue.enqueue(manga, chapters(1))
        queue.awaitIdle()

        assertEquals(NO_SPACE_REASON, queue.state.value.failures[downloadKey(manga.id, "/chapter/1")])
    }

    @Test
    fun `cancelling the waiting chapter removes it from the queue`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val recorder = Recorder(gate = gate)
        val queue = manager(recorder, File(temporary.root, "queue.txt"))

        queue.enqueue(manga, chapters(3))
        withTimeout(5_000) { queue.state.first { it.pending.size == 1 } }

        val waiting = queue.state.value.pending.single()
        queue.cancel(waiting.mangaId, waiting.chapterUrl)

        assertTrue(queue.state.value.pending.isEmpty())
        // Cancelling work that never started must not stop the two running.
        assertEquals(DownloadBudget.CONCURRENCY, queue.state.value.active.size)

        gate.complete(Unit)
        queue.awaitIdle()
    }

    @Test
    fun `a queue written by the last launch is picked up by the next one`() = runBlocking {
        val file = File(temporary.root, "queue.txt")
        file.writeText("7\tmihon:1\t/chapter/9\tTitle\tChapter 9")

        val gate = CompletableDeferred<Unit>()
        val recorder = Recorder(gate = gate)
        val queue = manager(recorder, file)

        withTimeout(5_000) { queue.state.first { it.active.isNotEmpty() } }
        recorder.awaitStarted(1)
        assertEquals(listOf("/chapter/9"), recorder.started)
        assertEquals(
            "Chapter 9",
            queue.state.value.active.values.single().chapterName,
        )

        gate.complete(Unit)
        queue.awaitIdle()
    }

    @Test
    fun `pausing a waiting chapter keeps it until resumed`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val recorder = Recorder(gate = gate)
        val queue = manager(recorder, File(temporary.root, "queue.txt"))

        queue.enqueue(manga, chapters(3))
        withTimeout(5_000) { queue.state.first { it.pending.size == 1 } }
        val waiting = queue.state.value.pending.single()
        queue.pause(waiting.mangaId, waiting.chapterUrl)

        assertTrue(queue.state.value.pending.isEmpty())
        assertEquals(listOf(waiting), queue.state.value.paused)

        queue.resume(waiting.mangaId, waiting.chapterUrl)
        assertTrue(queue.state.value.paused.isEmpty())
        assertEquals(1, queue.state.value.pending.size)

        gate.complete(Unit)
        queue.awaitIdle()
        assertEquals(3, recorder.started.size)
    }

    @Test
    fun `a paused chapter survives a manager restart`() = runBlocking {
        val file = File(temporary.root, "queue.txt")
        val gate = CompletableDeferred<Unit>()
        val recorder = Recorder(gate = gate)
        val queue = manager(recorder, file)

        queue.enqueue(manga, chapters(1))
        withTimeout(5_000) { queue.state.first { it.active.isNotEmpty() } }
        queue.pause(manga.id, "/chapter/1")
        assertEquals(1, queue.state.value.paused.size)

        val reopened = manager(Recorder(), file)
        assertTrue(reopened.state.value.pending.isEmpty())
        assertEquals(listOf("/chapter/1"), reopened.state.value.paused.map { it.chapterUrl })
        reopened.cancel(manga.id, "/chapter/1")
        assertTrue(reopened.state.value.paused.isEmpty())
    }

    @Test
    fun `a failed chapter can be retried without re-enqueueing by hand`() = runBlocking {
        val recorder = Recorder(result = DownloadResult.Partial(0, 3, "HTTP 500"))
        val queue = manager(recorder, File(temporary.root, "queue.txt"))

        queue.enqueue(manga, chapters(1))
        queue.awaitIdle()
        val key = downloadKey(manga.id, "/chapter/1")
        assertTrue(queue.state.value.failedEntries.containsKey(key))

        assertTrue(queue.retry(manga.id, "/chapter/1"))
        withTimeout(5_000) { queue.state.first { it.failures.containsKey(key) && it.isIdle } }
        assertEquals(2, recorder.started.size)
    }

    @Test
    fun `a malformed line is dropped instead of breaking the launch`() = runBlocking {
        val file = File(temporary.root, "queue.txt")
        file.writeText("not-a-queue-line\n7\tmihon:1\t/chapter/9\tTitle\tChapter 9")

        val gate = CompletableDeferred<Unit>()
        val queue = manager(Recorder(gate = gate), file)

        withTimeout(5_000) { queue.state.first { it.active.isNotEmpty() } }
        assertEquals(1, queue.state.value.active.size)

        gate.complete(Unit)
        queue.awaitIdle()
    }
}
