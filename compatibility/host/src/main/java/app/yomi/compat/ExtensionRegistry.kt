package app.yomi.compat

import android.content.Context
import android.util.Log
import dalvik.system.DexClassLoader
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import java.io.File
import java.security.MessageDigest

data class ExtensionMetadata(
    val key: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val sourceId: String,
    val sha256: String,
    val certificateSha256: String,
    val entryClass: String = "keiyoushi.source.Generated",
)

class LoadedExtension(
    val key: String,
    val apk: File,
    val classLoader: DexClassLoader,
    val sources: List<Source>,
)

/**
 * Small on-device stand-in for a future extension store. It deliberately owns
 * no library data: removing an extension must never touch the separate library
 * preferences, which is the property M2 has to demonstrate.
 */
class ExtensionRegistry(private val context: Context) {
    private val installedPrefs =
        context.getSharedPreferences("m2_installed_extensions", Context.MODE_PRIVATE)

    private val libraryPrefs =
        context.getSharedPreferences("m2_library_records", Context.MODE_PRIVATE)

    private val active = mutableMapOf<String, LoadedExtension>()
    private val lock = Any()

    fun install(metadata: ExtensionMetadata, sourceApk: File): LoadedExtension {
        require(sourceApk.isFile) { "Missing extension APK: ${sourceApk.absolutePath}" }
        val destination = installedApk(metadata.key)
        destination.parentFile?.mkdirs()
        // Android 14+ refuses to load dex from a file the app can still write
        // ("Writable dex file ... is not allowed"), so replace any old copy and
        // make the new one read-only before the class loader ever sees it.
        if (destination.exists()) destination.delete()
        sourceApk.copyTo(destination, overwrite = true)
        check(destination.setReadOnly()) { "Could not mark ${destination.name} read-only" }

        val actualHash = sha256(destination)
        require(actualHash.equals(metadata.sha256, ignoreCase = true)) {
            "APK hash mismatch for ${metadata.key}: expected ${metadata.sha256}, got $actualHash"
        }

        installedPrefs.edit()
            .putBoolean(installedKey(metadata.key), true)
            .putBoolean(enabledKey(metadata.key), true)
            .putString(packageKey(metadata.key), metadata.packageName)
            .putString(versionKey(metadata.key), metadata.versionName)
            .putLong(versionCodeKey(metadata.key), metadata.versionCode)
            .putString(sourceIdKey(metadata.key), metadata.sourceId)
            .putString(certificateKey(metadata.key), metadata.certificateSha256)
            .putString(entryClassKey(metadata.key), metadata.entryClass)
            .apply()

        return load(metadata.key)
            ?: error("Installed ${metadata.key} but could not load it")
    }

    fun load(key: String): LoadedExtension? = synchronized(lock) {
        val apk = installedApk(key)
        if (!apk.isFile) {
            active.remove(key)
            return null
        }

        val loader = DexClassLoader(
            apk.absolutePath,
            null,
            null,
            context.classLoader,
        )
        val entryName = installedPrefs.getString(entryClassKey(key), "keiyoushi.source.Generated")
            ?: "keiyoushi.source.Generated"
        val entry = Class.forName(entryName, true, loader)
        val instance = entry.getDeclaredConstructor().newInstance()

        val sources = when (instance) {
            is SourceFactory -> instance.createSources()
            is Source -> listOf(instance)
            else -> error("$entryName is neither a Source nor a SourceFactory")
        }
        require(sources.isNotEmpty()) { "$entryName returned no sources" }

        val loaded = LoadedExtension(key, apk, loader, sources)
        active[key] = loaded
        Log.i(TAG, "loaded $key from ${apk.name}: ${sources.joinToString { "${it.name}" }}")
        loaded
    }

    fun sources(key: String): List<Source> = synchronized(lock) {
        active[key]?.sources ?: emptyList()
    }

    fun isEnabled(key: String): Boolean =
        installedPrefs.getBoolean(enabledKey(key), false)

    fun disable(key: String) {
        installedPrefs.edit().putBoolean(enabledKey(key), false).apply()
        synchronized(lock) { active.remove(key) }
    }

    fun enable(key: String): LoadedExtension? {
        installedPrefs.edit().putBoolean(enabledKey(key), true).apply()
        return load(key)
    }

    fun remove(key: String) {
        synchronized(lock) { active.remove(key) }
        installedApk(key).delete()
        installedPrefs.edit()
            .remove(installedKey(key))
            .remove(enabledKey(key))
            .remove(packageKey(key))
            .remove(versionKey(key))
            .remove(versionCodeKey(key))
            .remove(sourceIdKey(key))
            .remove(certificateKey(key))
            .remove(entryClassKey(key))
            .apply()
    }

    fun reloadAll(): Map<String, Throwable> {
        synchronized(lock) { active.clear() }
        val failures = linkedMapOf<String, Throwable>()
        for (key in installedKeys()) {
            if (!isEnabled(key)) continue
            try {
                load(key)
            } catch (t: Throwable) {
                Log.e(TAG, "failed to reload $key", t)
                failures[key] = t
            }
        }
        return failures
    }

    fun installedKeys(): List<String> = installedPrefs.all.keys
        .filter { it.startsWith(INSTALLED_PREFIX) && installedPrefs.getBoolean(it, false) }
        .map { it.removePrefix(INSTALLED_PREFIX) }
        .sorted()

    fun installedApk(key: String): File = File(extensionDir(), "$key.apk")

    fun installedHash(key: String): String? =
        installedApk(key).takeIf { it.isFile }?.let(::sha256)

    fun recordLibrary(key: String, title: String, progress: Int) {
        libraryPrefs.edit()
            .putString("title_$key", title)
            .putInt("progress_$key", progress)
            .apply()
    }

    fun libraryRecord(key: String): Pair<String, Int>? {
        val title = libraryPrefs.getString("title_$key", null) ?: return null
        return title to libraryPrefs.getInt("progress_$key", 0)
    }

    private fun extensionDir(): File = File(context.filesDir, "m2-extensions").apply { mkdirs() }

    private fun installedKey(key: String) = "$INSTALLED_PREFIX$key"
    private fun enabledKey(key: String) = "enabled_$key"
    private fun packageKey(key: String) = "package_$key"
    private fun versionKey(key: String) = "version_$key"
    private fun versionCodeKey(key: String) = "versionCode_$key"
    private fun sourceIdKey(key: String) = "sourceId_$key"
    private fun certificateKey(key: String) = "certificate_$key"
    private fun entryClassKey(key: String) = "entryClass_$key"

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val TAG = "M2Compat"
        const val INSTALLED_PREFIX = "installed_"
    }
}
