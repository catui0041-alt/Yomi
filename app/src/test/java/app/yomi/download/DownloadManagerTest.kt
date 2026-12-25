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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private class ProgressRecorder(
        private val gate: CompletableDeferred<Unit>,
    ) : ChapterDownloader {
        val started: MutableList<String> = CopyOnWriteArrayList()

        @Volatile
        var progress: ((Int, Int) -> Unit)? = null

        override suspend fun download(
            manga: MangaEntity,
            chapter: ChapterEntity,
            onProgress: (stored: Int, total: Int) -> Unit,
        ): DownloadResult {
            started += chapter.url
            progress = onProgress
            gate.await()
            return DownloadResult.Stored(1)
        }
    }

    private suspend fun awaitQueue(file: File, predicate: (JsonObject) -> Boolean) {
        withTimeout(5_000) {
            while (true) {
                val root = runCatching {
                    Json.parseToJsonElement(file.readText()).jsonObject
                }.getOrNull()
                if (root != null && runCatching { predicate(root) }.getOrDefault(false)) {
                    return@withTimeout
                }
                delay(10)
            }
        }
    }

    @Test
    fun `special characters survive the json queue round trip`() = runBlocking {
        val file = File(temporary.root, "queue.txt")
        val weirdManga = manga.copy(
            sourceId = "mihon:1\t\"quoted\"\\back\nعربي",
            title = "Title\twith\nnewline \"quotes\" \\ and العربية",
        )
        val weirdChapter = ChapterEntity(
            mangaId = manga.id,
            url = "/chapter/1?q=\"a\"\\b\nالعربية",
            name = "Chapter\t1\n\"العربية\"\\",
            number = 1f,
        )
        val expected = QueuedChapter(
            mangaId = manga.id,
            sourceId = weirdManga.sourceId,
            chapterUrl = weirdChapter.url,
            mangaTitle = weirdManga.title,
            chapterName = weirdChapter.name,
        )

        val firstGate = CompletableDeferred<Unit>()
        val first = manager(Recorder(gate = firstGate), file)
        first.enqueue(weirdManga, listOf(weirdChapter))
        withTimeout(5_000) { first.state.first { it.active.isNotEmpty() } }
        first.pause(manga.id, weirdChapter.url)
        awaitQueue(file) { root ->
            root["paused"]?.jsonArray?.size == 1
        }

        val secondGate = CompletableDeferred<Unit>()
        val second = manager(Recorder(gate = secondGate), file)
        assertEquals(listOf(expected), second.state.value.paused)

        second.resume(manga.id, weirdChapter.url)
        withTimeout(5_000) { second.state.first { it.active.isNotEmpty() } }
        assertEquals(listOf(expected), second.state.value.active.values.toList())

        secondGate.complete(Unit)
        second.awaitIdle()
    }

    @Test
    fun `an active json entry is re-added as pending and downloaded on startup`() = runBlocking {
        val file = File(temporary.root, "queue.txt")
        file.writeText(
            """{"version":1,"pending":[],"paused":[],"active":[{"mangaId":7,"sourceId":"mihon:1","chapterUrl":"/chapter/9","mangaTitle":"Title","chapterName":"Chapter 9"}]}""",
        )
        val gate = CompletableDeferred<Unit>()
        val recorder = Recorder(gate = gate)
        val queue = manager(recorder, file)

        withTimeout(5_000) { queue.state.first { it.active.isNotEmpty() } }
        recorder.awaitStarted(1)
        assertEquals(listOf("/chapter/9"), recorder.started)

        gate.complete(Unit)
        queue.awaitIdle()
    }

    @Test
    fun `saving writes valid json atomically and leaves no temp files`() = runBlocking {
        val file = File(temporary.root, "queue.txt")
        val gate = CompletableDeferred<Unit>()
        val recorder = Recorder(gate = gate)
        val queue = manager(recorder, file)

        queue.enqueue(manga, chapters(3))
        awaitQueue(file) { root ->
            root["pending"]?.jsonArray?.size == 1 && root["active"]?.jsonArray?.size == 2
        }
        assertEquals("1", file.readText().let { Json.parseToJsonElement(it).jsonObject["version"]?.jsonPrimitive?.content })
        assertEquals(listOf("queue.txt"), temporary.root.list()!!.toList())
        assertFalse(File(temporary.root, "queue.txt.tmp").exists())

        gate.complete(Unit)
        queue.awaitIdle()
        awaitQueue(file) { root ->
            root["pending"]?.jsonArray?.isEmpty() == true &&
                root["paused"]?.jsonArray?.isEmpty() == true &&
                root["active"]?.jsonArray?.isEmpty() == true
        }
        assertEquals(listOf("queue.txt"), temporary.root.list()!!.toList())
    }

    @Test
    fun `malformed json falls back to legacy lines without crashing`() = runBlocking {
        val file = File(temporary.root, "queue.txt")
        file.writeText("{\"version\":1,\"pending\":[\n7\tmihon:1\t/chapter/9\tTitle\tChapter 9")

        val gate = CompletableDeferred<Unit>()
        val recorder = Recorder(gate = gate)
        val queue = manager(recorder, file)

        withTimeout(5_000) { queue.state.first { it.active.isNotEmpty() } }
        recorder.awaitStarted(1)
        assertEquals(listOf("/chapter/9"), recorder.started)

        gate.complete(Unit)
        queue.awaitIdle()
    }

    @Test
    fun `duplicate entries are dropped when loading the queue`() = runBlocking {
        val file = File(temporary.root, "queue.txt")
        file.writeText(
            """{"version":1,"pending":[{"mangaId":7,"sourceId":"mihon:1","chapterUrl":"/chapter/1","mangaTitle":"Title","chapterName":"Chapter 1"},{"mangaId":7,"sourceId":"mihon:1","chapterUrl":"/chapter/1","mangaTitle":"Title","chapterName":"Chapter 1"}],"paused":[{"mangaId":7,"sourceId":"mihon:1","chapterUrl":"/chapter/2","mangaTitle":"Title","chapterName":"Chapter 2"},{"mangaId":7,"sourceId":"mihon:1","chapterUrl":"/chapter/3","mangaTitle":"Title","chapterName":"Chapter 3"}],"active":[{"mangaId":7,"sourceId":"mihon:1","chapterUrl":"/chapter/1","mangaTitle":"Title","chapterName":"Chapter 1"},{"mangaId":7,"sourceId":"mihon:1","chapterUrl":"/chapter/2","mangaTitle":"Title","chapterName":"Chapter 2"}]}""",
        )
        val gate = CompletableDeferred<Unit>()
        val recorder = Recorder(gate = gate)
        val queue = manager(recorder, file)

        withTimeout(5_000) { queue.state.first { it.active.size == 2 } }
        recorder.awaitStarted(2)
        assertEquals(listOf("/chapter/1", "/chapter/2"), recorder.started.sorted())
        assertEquals(listOf("/chapter/3"), queue.state.value.paused.map { it.chapterUrl })
        assertTrue(queue.state.value.pending.isEmpty())

        gate.complete(Unit)
        withTimeout(5_000) { queue.state.first { it.active.isEmpty() && it.pending.isEmpty() } }
        queue.cancel(manga.id, "/chapter/3")
    }

    @Test
    fun `progress updates do not rewrite the queue file`() = runBlocking {
        val file = File(temporary.root, "queue.txt")
        val gate = CompletableDeferred<Unit>()
        val recorder = ProgressRecorder(gate)
        val queue = manager(recorder, file)

        queue.enqueue(manga, chapters(1))
        awaitQueue(file) { root -> root["active"]?.jsonArray?.size == 1 }
        val report = withTimeout(5_000) {
            var callback = recorder.progress
            while (callback == null) {
                delay(10)
                callback = recorder.progress
            }
            callback!!
        }

        file.writeText("sentinel")
        report(1, 3)
        val key = downloadKey(manga.id, "/chapter/1")
        withTimeout(5_000) { queue.state.first { it.progress[key] == (1 to 3) } }
        assertEquals("sentinel", file.readText())

        gate.complete(Unit)
        queue.awaitIdle()
        awaitQueue(file) { root -> root["active"]?.jsonArray?.isEmpty() == true }
    }
}
