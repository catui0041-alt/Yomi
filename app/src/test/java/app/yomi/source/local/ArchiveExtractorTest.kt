package app.yomi.source.local

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArchiveExtractorTest {

    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `cache key is stable for identical inputs`() {
        val first = ArchiveExtractor.cacheKey("shelf", "Title/Chapter 1.cbz", 1200L, 5000L)
        val second = ArchiveExtractor.cacheKey("shelf", "Title/Chapter 1.cbz", 1200L, 5000L)

        assertEquals(first, second)
        assertEquals(64, first.length)
    }

    @Test
    fun `cache key differs across scope path size and modification time`() {
        val base = ArchiveExtractor.cacheKey("shelf", "Title A/Chapter 1.cbz", 1200L, 5000L)

        assertNotEquals(base, ArchiveExtractor.cacheKey("saf", "Title A/Chapter 1.cbz", 1200L, 5000L))
        assertNotEquals(base, ArchiveExtractor.cacheKey("shelf", "Title B/Chapter 1.cbz", 1200L, 5000L))
        assertNotEquals(base, ArchiveExtractor.cacheKey("shelf", "Title A/Chapter 1.cbz", 1201L, 5000L))
        assertNotEquals(base, ArchiveExtractor.cacheKey("shelf", "Title A/Chapter 1.cbz", 1200L, 5001L))
        // Length-prefixing keeps field boundaries unambiguous.
        assertNotEquals(
            ArchiveExtractor.cacheKey("shelf", "ab|c", 1L, 2L),
            ArchiveExtractor.cacheKey("shelf", "a|bc", 1L, 2L),
        )
    }

    @Test
    fun `duplicate basenames in nested folders keep order and content`() {
        val archive = File(temporary.root, "dup.cbz").apply {
            writeBytes(
                zip(
                    "ch1/001.jpg" to "first".toByteArray(),
                    "ch2/001.jpg" to "second".toByteArray(),
                    "ch3/001.jpg" to "third".toByteArray(),
                ),
            )
        }
        val target = File(temporary.root, "out")

        val result = ArchiveExtractor.extractDetailed(archive, target)

        assertFalse(result.failed)
        assertFalse(result.truncated)
        assertEquals(3, result.images)
        assertEquals(3, result.entries)
        assertEquals(
            listOf("00000-001.jpg", "00001-001.jpg", "00002-001.jpg"),
            result.files.map { it.name },
        )
        assertEquals(
            listOf("first", "second", "third"),
            result.files.map { it.readText() },
        )
        assertTrue(result.files.all { it.parentFile == target })
    }

    @Test
    fun `non-image entries are ignored and traversal is flattened to the basename`() {
        val target = File(temporary.root, "out")
        val data = zip(
            "note.txt" to "hello".toByteArray(),
            "folder/" to ByteArray(0),
            "nested/" to ByteArray(0),
            "../../escape.jpg" to "safe".toByteArray(),
            "dir\\more\\page.png" to ByteArray(4) { 1 },
        )

        val result = ArchiveExtractor.extractDetailed(
            ByteArrayInputStream(data),
            target,
        )

        assertFalse(result.failed)
        assertEquals(2, result.images)
        assertEquals(listOf("00000-escape.jpg", "00001-page.png"), result.files.map { it.name })
        assertTrue(result.files.all { it.parentFile == target })
        assertFalse(File(temporary.root, "escape.jpg").exists())
        assertFalse(File(temporary.root.parentFile, "escape.jpg").exists())
    }

    @Test
    fun `entry limit truncates and reports entry-limit`() {
        val target = File(temporary.root, "out")
        val data = zip(
            "a/1.jpg" to ByteArray(10) { 1 },
            "b/2.jpg" to ByteArray(10) { 2 },
            "c/3.jpg" to ByteArray(10) { 3 },
        )

        val result = ArchiveExtractor.extractDetailed(
            ByteArrayInputStream(data),
            target,
            maxEntries = 2,
        )

        assertFalse(result.failed)
        assertTrue(result.truncated)
        assertEquals(ArchiveExtractor.REASON_ENTRY_LIMIT, result.reason)
        assertEquals(2, result.files.size)
        assertEquals(2, result.images)
        assertEquals(3, result.entries)
        assertNotNull(ArchiveExtractor.warningIn(target))
    }

    @Test
    fun `byte limit stops before overflow and never keeps a partial image`() {
        val target = File(temporary.root, "out")
        val data = zip(
            "1.jpg" to ByteArray(600) { 1 },
            "2.jpg" to ByteArray(600) { 2 },
            "3.jpg" to ByteArray(600) { 3 },
        )

        val result = ArchiveExtractor.extractDetailed(
            ByteArrayInputStream(data),
            target,
            maxEntries = 100,
            maxBytes = 1000,
        )

        assertFalse(result.failed)
        assertTrue(result.truncated)
        assertEquals(ArchiveExtractor.REASON_BYTE_LIMIT, result.reason)
        assertEquals(1, result.files.size)
        assertEquals(1, result.images)
        assertEquals(600L, result.bytesWritten)
        assertTrue(result.bytesWritten <= 1000L)
        assertEquals(600L, result.files.single().length())
        assertEquals(1, target.listFiles().orEmpty().count { it.extension == "jpg" })
    }

    @Test
    fun `corrupt archive returns empty result and removes leftover files`() {
        val target = File(temporary.root, "out").apply {
            mkdirs()
            resolve("stale.jpg").writeText("old")
        }
        val garbage = "this is not a zip archive at all".toByteArray()

        val result = ArchiveExtractor.extractDetailed(
            ByteArrayInputStream(garbage),
            target,
        )

        assertTrue(result.failed)
        assertEquals(ArchiveExtractor.REASON_CORRUPT, result.reason)
        assertTrue(result.files.isEmpty())
        assertEquals(0, result.images)
        assertTrue(target.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `complete extraction leaves no warning marker`() {
        val target = File(temporary.root, "out")
        val data = zip("only.jpg" to ByteArray(16) { 3 })

        val result = ArchiveExtractor.extractDetailed(ByteArrayInputStream(data), target)

        assertFalse(result.truncated)
        assertFalse(result.failed)
        assertNull(ArchiveExtractor.warningIn(target))
        assertEquals(listOf("00000-only.jpg"), result.files.map { it.name })
    }

    @Test
    fun `legacy extract returns the same image list`() {
        val archive = File(temporary.root, "legacy.cbz").apply {
            writeBytes(zip("x/cover.png" to ByteArray(8) { 7 }))
        }
        val target = File(temporary.root, "out-legacy")

        val files = ArchiveExtractor.extract(archive, target)

        assertEquals(listOf("00000-cover.png"), files.map { it.name })
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((name, data) in entries) {
                zip.putNextEntry(ZipEntry(name))
                if (data.isNotEmpty()) zip.write(data)
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }
}
