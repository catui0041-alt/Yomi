package app.yomi.extensions

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import dalvik.system.DexClassLoader
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class LoadedExtension(
    val packageName: String,
    val entryClass: String,
    val sources: List<Source>,
)

/**
 * Owns the installed extension APKs and the class loaders behind them.
 *
 * Guarantees that matter for the rest of the app:
 * - an extension becomes visible only after its APK loads a source successfully;
 * - the stored APK is read-only before Android 14's writable-dex rule applies;
 * - a changed APK hash refuses to load, so a file swapped under us is detected;
 * - a failed extension never throws into the UI and never touches the library.
 *
 * The manager keeps its state on disk. A process restart reconstructs every
 * enabled extension from that file, exactly like the M2 gate does.
 */
class ExtensionManager(private val context: Context) {

    private val directory = File(context.filesDir, "extensions")
    private val recordsFile = File(directory, "installed.json")
    private val lock = Any()

    private val loaded = mutableMapOf<String, LoadedExtension>()
    private val attempted = mutableSetOf<String>()

    private var records: MutableList<ExtensionRecord> =
        ExtensionRecords.decode(readRecords()).toMutableList()

    init {
        directory.mkdirs()
        // Stale temporary files from an interrupted install are never useful.
        directory.listFiles { file -> file.name.startsWith("install-") }?.forEach { it.delete() }
        save()
    }

    fun installed(): List<ExtensionRecord> = synchronized(lock) {
        records.sortedWith(compareBy({ it.name.lowercase() }, { it.packageName }))
    }

    fun record(packageName: String): ExtensionRecord? = synchronized(lock) {
        records.firstOrNull { it.packageName == packageName }
    }

    /**
     * Raw extension sources for the app adapter. Loading happens on first use so
     * app start stays free of dex work; a failed extension is recorded once per
     * process instead of retried on every screen.
     */
    fun sources(): List<Source> = synchronized(lock) {
        loadPendingLocked()
        records
            .filter { it.enabled && it.error == null }
            .flatMap { loaded[it.packageName]?.sources.orEmpty() }
    }

    suspend fun install(uri: Uri): ExtensionRecord = withContext(Dispatchers.IO) {
        directory.mkdirs()
        val temp = File(directory, "install-${System.currentTimeMillis()}.apk")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IOException("Could not read the selected file.")

            val info = archiveInfo(temp)
                ?: throw IOException("The selected file is not a valid APK.")
            require(info.packageName != context.packageName) {
                "That is Yomi itself, not an extension."
            }
            val applicationInfo = info.applicationInfo
                ?: throw IOException("The APK has no application entry.")
            val certificate = certificateSha256(info)
                ?: throw IOException("The APK is not signed.")
            val name = runCatching {
                context.packageManager.getApplicationLabel(applicationInfo).toString()
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: info.packageName
            val entry = applicationInfo.metaData
                ?.getString(ENTRY_METADATA)
                ?.takeIf { it.isNotBlank() }

            synchronized(lock) {
                val destination = apkFor(info.packageName)
                val backup = File(directory, "${info.packageName}.bak")
                if (backup.exists()) backup.delete()
                if (destination.exists() && !destination.renameTo(backup)) {
                    destination.delete()
                }
                temp.renameTo(destination).let { moved ->
                    if (!moved) {
                        temp.copyTo(destination, overwrite = true)
                        temp.delete()
                    }
                }
                check(destination.setReadOnly()) {
                    "Could not mark the extension APK read-only."
                }

                val draft = ExtensionRecord(
                    packageName = info.packageName,
                    name = name,
                    versionName = info.versionName ?: "?",
                    versionCode = info.longVersionCode,
                    sha256 = sha256(destination),
                    certificateSha256 = certificate,
                    entryClass = entry ?: DEFAULT_ENTRY,
                    enabled = true,
                    installedAt = System.currentTimeMillis(),
                )

                val extension = try {
                    loaded.remove(info.packageName)
                    attempted += info.packageName
                    loadLocked(draft)
                } catch (error: Exception) {
                    // Keep the extension that was already working, if any.
                    destination.delete()
                    if (backup.exists()) backup.renameTo(destination)
                    throw IllegalStateException(
                        error.message ?: error::class.simpleName
                            ?: "The extension could not be loaded.",
                        error,
                    )
                }

                val record = draft.copy(
                    entryClass = extension.entryClass,
                    sourceNames = extension.sources.map { it.name },
                    sourceIds = extension.sources.map { it.id.toString() },
                    error = null,
                )
                backup.delete()
                records.removeAll { it.packageName == record.packageName }
                records += record
                loaded[record.packageName] = extension
                save()
                record
            }
        } catch (error: Exception) {
            temp.delete()
            throw error
        }
    }

    /** Enables or disables an extension without touching the library. */
    fun setEnabled(packageName: String, enabled: Boolean): ExtensionRecord? = synchronized(lock) {
        val record = records.firstOrNull { it.packageName == packageName } ?: return null
        if (!enabled) {
            loaded.remove(packageName)
            attempted += packageName
            replace(record.copy(enabled = false))
            return record.copy(enabled = false)
        }

        attempted.remove(packageName)
        replace(record.copy(enabled = true, error = null))
        loadPendingLocked()
        records.firstOrNull { it.packageName == packageName }
    }

    /** Deletes the APK and its record. Library rows that used it stay put. */
    fun remove(packageName: String): Boolean = synchronized(lock) {
        val record = records.firstOrNull { it.packageName == packageName } ?: return false
        loaded.remove(packageName)
        attempted.remove(packageName)
        apkFor(packageName).delete()
        File(directory, "${packageName}.bak").delete()
        records.remove(record)
        save()
        true
    }

    private fun loadPendingLocked() {
        var changed = false
        records.filter { it.enabled }.forEach { record ->
            if (loaded.containsKey(record.packageName)) return@forEach
            if (record.packageName in attempted && record.error != null) return@forEach
            attempted += record.packageName
            runCatching { loadLocked(record) }
                .onSuccess { extension ->
                    loaded[record.packageName] = extension
                    val updated = record.copy(
                        entryClass = extension.entryClass,
                        sourceNames = extension.sources.map { it.name },
                        sourceIds = extension.sources.map { it.id.toString() },
                        error = null,
                    )
                    if (updated != record) {
                        replace(updated)
                        changed = true
                    }
                }
                .onFailure { error ->
                    Log.w(TAG, "Extension ${record.packageName} failed to load", error)
                    replace(
                        record.copy(
                            error = error.message ?: error::class.simpleName
                                ?: "The extension could not be loaded.",
                        ),
                    )
                    changed = true
                }
        }
        if (changed) save()
    }

    private fun loadLocked(record: ExtensionRecord): LoadedExtension {
        val apk = apkFor(record.packageName)
        if (!apk.isFile) throw IOException("The extension APK is missing.")
        if (!sha256(apk).equals(record.sha256, ignoreCase = true)) {
            throw SecurityException("The extension APK changed after installation.")
        }

        val loader = DexClassLoader(apk.absolutePath, null, null, context.classLoader)
        val entry = entryClass(loader, record)
        val instance = entry.getDeclaredConstructor().newInstance()
        val sources = when (instance) {
            is SourceFactory -> instance.createSources()
            is Source -> listOf(instance)
            else -> throw IllegalStateException("${entry.name} is not an extension entry point.")
        }
        if (sources.isEmpty()) {
            throw IllegalStateException("${entry.name} returned no sources.")
        }
        return LoadedExtension(record.packageName, entry.name, sources)
    }

    private fun entryClass(loader: DexClassLoader, record: ExtensionRecord): Class<*> {
        val candidates = buildList {
            if (record.entryClass != DEFAULT_ENTRY) add(record.entryClass)
            add(DEFAULT_ENTRY)
            add("${record.packageName}.Generated")
            add("${record.packageName}.SourceFactory")
            add("${record.packageName}.source.Generated")
        }.distinct()

        val failures = mutableListOf<String>()
        for (name in candidates) {
            val type = runCatching { Class.forName(name, false, loader) }.getOrNull()
            if (type == null) {
                failures += "$name missing"
                continue
            }
            if (SourceFactory::class.java.isAssignableFrom(type) || Source::class.java.isAssignableFrom(type)) {
                return type
            }
            failures += "$name has the wrong type"
        }
        throw IllegalStateException(
            "No extension entry point found (${failures.joinToString("; ")}).",
        )
    }

    private fun archiveInfo(apk: File): android.content.pm.PackageInfo? = runCatching {
        context.packageManager.getPackageArchiveInfo(
            apk.absolutePath,
            PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_META_DATA,
        )
    }.getOrNull()

    private fun certificateSha256(info: android.content.pm.PackageInfo): String? {
        val signer = info.signingInfo?.apkContentsSigners?.firstOrNull() ?: return null
        return MessageDigest.getInstance("SHA-256")
            .digest(signer.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun apkFor(packageName: String): File = File(directory, "$packageName.apk")

    private fun replace(record: ExtensionRecord) {
        records.removeAll { it.packageName == record.packageName }
        records += record
    }

    private fun readRecords(): String? = runCatching {
        if (recordsFile.isFile) recordsFile.readText() else null
    }.getOrNull()

    private fun save() {
        runCatching {
            directory.mkdirs()
            val temp = File(directory, "installed.json.tmp")
            temp.writeText(ExtensionRecords.encode(records))
            if (!temp.renameTo(recordsFile)) {
                temp.copyTo(recordsFile, overwrite = true)
                temp.delete()
            }
        }.onFailure { Log.w(TAG, "Could not save the extension catalogue", it) }
    }

    companion object {
        private const val TAG = "YomiExtensions"
        private const val DEFAULT_ENTRY = "keiyoushi.source.Generated"
        private const val ENTRY_METADATA = "tachiyomi.extension.class"
    }
}
