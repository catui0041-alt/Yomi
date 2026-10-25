package app.yomi.compat

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.UnknownHostException

/**
 * M2 feasibility gate: run the three pinned Keiyoushi APKs through the real
 * TachiyomiX 1.6 code path on a device.
 *
 * Each gate is recorded as its own evidence line, so a failing website produces
 * a precise "this gate failed" report instead of hiding the other 90% of the
 * work. Every line is tagged [EVIDENCE_TAG] for `adb logcat` collection.
 *
 * The APKs are staged by `tools/ci_extension_inventory.py --stage`, which
 * verifies size, SHA-256 and signing certificate on the runner first. The
 * registry re-checks the hash on device before loading any class.
 */
@RunWith(AndroidJUnit4::class)
class M2RuntimeTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val assets = InstrumentationRegistry.getInstrumentation().context.assets

    private val registry: ExtensionRegistry get() = CompatHost.registry

    private val results = mutableListOf<Gate>()

    @Before
    fun reset() {
        registry.installedKeys().forEach(registry::remove)
        results.clear()
    }

    @Test(timeout = 300_000)
    fun comicFuryHtmlSource() = runFixture("comicfury")

    @Test(timeout = 300_000)
    fun pepperCarrotJsonSource() = runFixture("peppercarrot")

    @Test(timeout = 300_000)
    fun webtoonsHeadersAndSession() = runFixture("webtoons")

    /** Disable, enable, cold load and removal must not touch library records. */
    @Test(timeout = 180_000)
    fun lifecycleKeepsLibraryRecords() = runBlocking {
        val fixture = fixtures().first { it.key == "comicfury" }
        val extension = gate("${fixture.key}.lifecycle.install") { install(fixture) }
        val source = extension!!.sources.first()

        registry.recordLibrary(fixture.key, TITLE, PROGRESS)

        gate("${fixture.key}.lifecycle.disable") {
            registry.disable(fixture.key)
            assertFalse(registry.isEnabled(fixture.key))
            assertTrue(registry.sources(fixture.key).isEmpty())
        }

        gate("${fixture.key}.lifecycle.enable") {
            val enabled = registry.enable(fixture.key)
                ?: error("enable() returned null")
            assertTrue(registry.isEnabled(fixture.key))
            assertEquals(extension.sources.size, enabled.sources.size)
            assertEquals(source.id, enabled.sources.first().id)
        }

        // A real process restart reruns Application.onCreate. A fresh registry
        // over the same persisted preferences runs exactly that reconstruction
        // path, so this proves reload-from-disk without pretending to reboot.
        gate("${fixture.key}.lifecycle.coldLoad") {
            val cold = ExtensionRegistry(context)
            val failures = cold.reloadAll()
            assertTrue("reload failures: ${failures.keys}", failures.isEmpty())
            assertEquals(extension.sources.size, cold.sources(fixture.key).size)
            assertEquals(source.id, cold.sources(fixture.key).first().id)
            assertEquals(TITLE to PROGRESS, cold.libraryRecord(fixture.key))
        }

        gate("${fixture.key}.lifecycle.removeKeepsLibrary") {
            val cold = ExtensionRegistry(context)
            cold.remove(fixture.key)
            assertFalse(cold.installedApk(fixture.key).exists())
            assertTrue(cold.installedKeys().isEmpty())
            assertEquals(TITLE to PROGRESS, cold.libraryRecord(fixture.key))
        }

        finish()
    }

    private fun runFixture(key: String) = runBlocking {
        val fixture = fixtures().first { it.key == key }
        val extension = gate("$key.installAndLoad") { install(fixture) }
        val source = extension!!.sources.first()

        // Several samples expose more than one source (Comic Fury ships 14), so
        // the index id must appear among them rather than be the first one. A
        // mismatch here means Yomi would store a different source key than the
        // Keiyoushi catalogue, which would break an import from Mihon.
        gate("$key.sourceId") {
            val loaded = extension.sources.map { "${it.name}=${it.id}" }
            assertTrue(
                "index id ${fixture.sourceId} not in $loaded",
                extension.sources.any { it.id.toString() == fixture.sourceId },
            )
            "sources=${loaded.size} index=${fixture.sourceId} ids=$loaded"
        }

        val listing = gate("$key.popular") {
            // The emulator's DNS resolver can lag the boot by a few seconds. That
            // is a harness problem, not a source failure, so give it three tries
            // before the gate is recorded as failed.
            val page = withTimeout(120_000) { withNetworkRetry { source.getPopularManga(1) } }
            assertTrue("popular listing was empty", page.mangas.isNotEmpty())
            page
        }

        val first = gate("$key.detailsAndChapters") {
            val seeded = listing!!.mangas.first()
            val manga = SManga.create().apply {
                url = seeded.url
                title = seeded.title
            }
            val update = withTimeout(90_000) {
                source.getMangaUpdate(manga, emptyList(), fetchDetails = true, fetchChapters = true)
            }
            assertTrue("details returned no title", update.manga.title.isNotBlank())
            assertTrue("details returned no chapters", update.chapters.isNotEmpty())
            update
        }

        // Pepper&Carrot's extension deliberately rejects non-empty text queries;
        // docs/COMPATIBILITY.md records that, so it is not reported as a pass.
        if (key == "peppercarrot") {
            record(Gate("$key.search", Status.NOT_APPLICABLE, "source rejects text search"))
        } else {
            gate("$key.search") {
                val query = first!!.manga.title.removeSuffix(" ").take(12)
                val found = withTimeout(90_000) { source.getSearchManga(1, query, FilterList()) }
                assertTrue("search returned no items for '$query'", found.mangas.isNotEmpty())
            }
        }

        val chapter = gate("$key.pages") {
            val target = first!!.chapters.first()
            val pages = withTimeout(90_000) { source.getPageList(target) }
            assertTrue("page list was empty", pages.isNotEmpty())
            val page = pages.first { !it.imageUrl.isNullOrBlank() || it.url.isNotBlank() }
            page to pages.size
        }

        gate("$key.image") {
            val http = source as HttpSource
            val page = chapter!!.first
            if (page.imageUrl.isNullOrBlank()) {
                page.imageUrl = withTimeout(90_000) { http.getImageUrl(page) }
            }
            val request = http.imageRequestFor(page)
            val response = withTimeout(120_000) {
                CompatHost.network.client.newCall(request).execute()
            }
            response.use { result ->
                assertTrue("image HTTP ${result.code}", result.isSuccessful)
                val bytes = result.body.bytes()
                assertTrue("image body was ${bytes.size} bytes", bytes.size > 1024)
                val referer = request.header("Referer")
                if (key == "webtoons") {
                    assertTrue("webtoons image request carried no Referer", referer != null)
                }
                "http=${result.code} type=${result.body.contentType()} bytes=${bytes.size} " +
                    "referer=$referer pages=${chapter.second}"
            }
        }

        finish()
    }

    private fun install(fixture: Fixture): LoadedExtension {
        val apk = File(context.cacheDir, "${fixture.key}-fixture.apk")
        assets.open("apks/${fixture.key}.apk").use { input ->
            apk.outputStream().use { output -> input.copyTo(output) }
        }
        val loaded = registry.install(fixture.metadata(), apk)
        assertTrue("extension loaded no sources", loaded.sources.isNotEmpty())
        return loaded
    }

    private suspend fun <T> withNetworkRetry(block: suspend () -> T): T {
        var last: UnknownHostException? = null
        repeat(DNS_ATTEMPTS) { attempt ->
            try {
                return block()
            } catch (e: UnknownHostException) {
                last = e
                Log.w(TAG, "DNS attempt ${attempt + 1} failed: ${e.message}")
                if (attempt < DNS_ATTEMPTS - 1) delay(5_000)
            }
        }
        throw last ?: IllegalStateException("DNS retry exited without a result")
    }

    private suspend fun <T> gate(name: String, block: suspend () -> T): T? =
        try {
            val value = block()
            record(Gate(name, Status.PASS, describe(value)))
            value
        } catch (t: Throwable) {
            Log.e(TAG, "gate $name failed", t)
            record(Gate(name, Status.FAIL, t.message ?: t::class.simpleName.orEmpty()))
            null
        }

    private fun describe(value: Any?): String = when (value) {
        is String -> value
        is Source -> "name=${value.name} id=${value.id}"
        is LoadedExtension -> "sources=${value.sources.joinToString { it.name }}"
        else -> value?.let { it::class.simpleName.orEmpty() } ?: "ok"
    }

    private fun record(gate: Gate) {
        results += gate
        val line = JSONObject()
            .put("gate", gate.name)
            .put("status", gate.status.name)
            .put("detail", gate.detail)
        Log.i(EVIDENCE_TAG, line.toString())
    }

    private fun finish() {
        val failed = results.filter { it.status == Status.FAIL }
        val summary = results.joinToString(" | ") { "${it.name}=${it.status.name}" }
        Log.i(EVIDENCE_TAG, JSONObject().put("summary", summary).toString())
        assertTrue(
            "Failed gates: ${failed.joinToString { "'${it.name}': ${it.detail}" }}",
            failed.isEmpty(),
        )
    }

    private fun fixtures(): List<Fixture> {
        val text = assets.open("fixtures.json").bufferedReader().use { it.readText() }
        val extensions = JSONObject(text).getJSONArray("extensions")
        return (0 until extensions.length()).map { index ->
            val json = extensions.getJSONObject(index)
            Fixture(
                key = json.getString("key"),
                packageName = json.getString("packageName"),
                versionName = json.getString("versionName"),
                versionCode = json.getLong("versionCode"),
                sourceId = json.getString("sourceId"),
                sha256 = json.getString("sha256"),
                certificateSha256 = json.getString("certificateSha256"),
            )
        }
    }

    private fun Fixture.metadata() = ExtensionMetadata(
        key = key,
        packageName = packageName,
        versionName = versionName,
        versionCode = versionCode,
        sourceId = sourceId,
        sha256 = sha256,
        certificateSha256 = certificateSha256,
    )

    private data class Fixture(
        val key: String,
        val packageName: String,
        val versionName: String,
        val versionCode: Long,
        val sourceId: String,
        val sha256: String,
        val certificateSha256: String,
    )

    private data class Gate(val name: String, val status: Status, val detail: String)

    private enum class Status { PASS, FAIL, NOT_APPLICABLE }

    private companion object {
        const val TAG = "M2Runtime"
        const val EVIDENCE_TAG = "M2EVIDENCE"
        const val DNS_ATTEMPTS = 3
        const val TITLE = "M2 library record"
        const val PROGRESS = 7
    }
}
