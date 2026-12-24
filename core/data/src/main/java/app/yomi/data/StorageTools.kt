package app.yomi.data

import java.io.File
import java.util.Locale

/**
 * Accounting for the one directory the app may throw away: `cacheDir`.
 *
 * Nothing here touches the database, preferences, or the user's chosen shelf.
 * "Clear cache" must be a safe button, or people learn to fear it.
 */
object StorageTools {

    /** Total bytes of regular files below [dir]; missing paths count as zero. */
    fun bytesIn(dir: File): Long =
        dir.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() }

    /**
     * Deletes the children of [dir] and returns the bytes that were there.
     *
     * The directory itself survives: Android expects `cacheDir` to exist, and a
     * deleted root would only be recreated on the next image request anyway.
     */
    fun clear(dir: File): Long {
        var freed = 0L
        dir.listFiles().orEmpty().forEach { child ->
            freed += bytesIn(child)
            child.deleteRecursively()
        }
        return freed
    }

    /** Binary units, with one decimal only where it carries information. */
    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0)
        return when {
            safe < 1024 -> "$safe B"
            safe < 1024L * 1024 -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
            safe < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024))
            else -> String.format(Locale.US, "%.1f GB", safe / (1024.0 * 1024 * 1024))
        }
    }
}
