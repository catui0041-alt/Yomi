package app.yomi.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StorageToolsTest {

    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `bytesIn sums nested files and ignores missing paths`() {
        val root = temporary.newFolder("cache")
        File(root, "saf/a").apply { parentFile?.mkdirs() }.writeBytes(ByteArray(100))
        File(root, "shelf/b").apply { parentFile?.mkdirs() }.writeBytes(ByteArray(50))

        assertEquals(150L, StorageTools.bytesIn(root))
        assertEquals(0L, StorageTools.bytesIn(File(root, "missing")))
    }

    @Test
    fun `clear removes children but keeps the cache directory`() {
        val root = temporary.newFolder("cache")
        File(root, "saf/a").apply { parentFile?.mkdirs() }.writeBytes(ByteArray(100))
        File(root, "image_cache/b").apply { parentFile?.mkdirs() }.writeBytes(ByteArray(25))

        val freed = StorageTools.clear(root)

        assertEquals(125L, freed)
        assertTrue(root.isDirectory)
        assertFalse(File(root, "saf").exists())
        assertFalse(File(root, "image_cache").exists())
        assertEquals(0L, StorageTools.bytesIn(root))
    }

    @Test
    fun `formatBytes uses binary units with one decimal`() {
        assertEquals("0 B", StorageTools.formatBytes(0))
        assertEquals("1023 B", StorageTools.formatBytes(1023))
        assertEquals("1.5 KB", StorageTools.formatBytes(1536))
        assertEquals("2.0 MB", StorageTools.formatBytes(2L * 1024 * 1024))
        assertEquals("1.5 GB", StorageTools.formatBytes(1536L * 1024 * 1024))
        assertEquals("0 B", StorageTools.formatBytes(-5))
    }
}
