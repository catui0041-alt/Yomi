package app.yomi.extensions

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import dalvik.system.DexClassLoader
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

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
 * - dex loading, hashing and reflection run on [Dispatchers.IO], never from
 *   [sources] or from the main thread;
 * - the stored APK is read-only before Android 14's writable-dex rule applies;
 * - a changed APK hash or signing certificate refuses to load, so a file swapped
 *   under us is detected;
 * - a failed extension never throws into the UI and never touches the library;
 * - updates keep the pinned signer, reject downgrades and restore the previous
 *   APK/record if the new one fails to load.
 *
 * The manager keeps its state on disk. A process restart reconstructs every
 * enabled extension from that file, exactly like the M2 gate does.
 */
class ExtensionManager(
    private val context: Context,
    private val onChange: () -> Unit = {},
) {

    private val directory = File(context.filesDir, "extensions")
    private val recordsFile = File(directory, "installed.json")
    private val lock = Any()
    private val started = AtomicBoolean(false)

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
     * Starts the one-time background warm-up. Safe to call from the main
     * thread: it only flips the flag and launches the IO work.
     */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { warmUp() }
    }

    /**
     * Loads every enabled extension that has not been tried in this process.
     * Idempotent per record: [attempted] and [loaded] stop repeated dex work
     * when the app refreshes its source list.
     */
    suspend fun warmUp() = withContext(Dispatchers.IO) {
        val pending = synchronized(lock) {
            records.filter { it.enabled }.map { it.packageName }
        }
        for (packageName in pending) {
            val target = claimForLoad(packageName) ?: continue
            loadAndApply(target)
        }
    }

    /**
     * Raw extension sources for the app adapter. Only sources already loaded
     * are returned; this never touches dex, disk hashes or reflection and is
     * safe to call from the main thread.
     */
    fun sources(): List<Source> = synchronized(lock) {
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
            val newSha = sha256(temp)

            installPrepared(
                temp = temp,
                info = info,
                certificate = certificate,
                name = name,
                entry = entry,
                newSha = newSha,
            )
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    /** Enables or disables an extension without touching the library. */
    suspend fun setEnabled(packageName: String, enabled: Boolean): ExtensionRecord? =
        withContext(Dispatchers.IO) {
            if (!enabled) {
                val updated = synchronized(lock) {
                    val record = records.firstOrNull { it.packageName == packageName }
                        ?: return@synchronized null
                    loaded.remove(packageName)
                    attempted += packageName
                    val disabled = record.copy(enabled = false)
                    replace(disabled)
                    save()
                    disabled
                } ?: return@withContext null
                notifyChanged()
                return@withContext updated
            }

            synchronized(lock) {
                val current = records.firstOrNull { it.packageName == packageName }
                    ?: return@synchronized null
                val updated = current.copy(enabled = true, error = null)
                replace(updated)
                if (!loaded.containsKey(packageName)) attempted.remove(packageName)
                save()
                updated
            } ?: return@withContext null

            val claimed = claimForLoad(packageName)
            if (claimed == null) {
                notifyChanged()
                synchronized(lock) { records.firstOrNull { it.packageName == packageName } }
            } else {
                loadAndApply(claimed)
            }
        }

    /** Deletes the APK and its record. Library rows that used it stay put. */
    fun remove(packageName: String): Boolean {
        val removed = synchronized(lock) {
            val record = records.firstOrNull { it.packageName == packageName } ?: return false
            loaded.remove(packageName)
            attempted.remove(packageName)
            apkFor(packageName).delete()
            File(directory, "${packageName}.bak").delete()
            records.remove(record)
            save()
            true
        }
        if (removed) notifyChanged()
        return removed
    }

    /**
     * Swaps the APK in, validates trust rules, then loads it outside [lock] so
     * [sources] never waits for dex work. Any failure restores the previous
     * APK while leaves the old record and loaded source untouched.
     */
    private fun installPrepared(
        temp: File,
        info: PackageInfo,
        certificate: String,
        name: String,
        entry: String?,
        newSha: String,
    ): ExtensionRecord {
        val packageName = info.packageName
        val destination = apkFor(packageName)
        val backup = File(directory, "$packageName.bak")

        val draft = synchronized(lock) {
            val existing = records.firstOrNull { it.packageName == packageName }
            ExtensionPolicy.validateUpdate(
                existingVersionCode = existing?.versionCode,
                existingCert = existing?.certificateSha256,
                newVersionCode = info.longVersionCode,
                newCert = certificate,
            )
            if (backup.exists() && !backup.delete()) {
                throw IOException("Could not clear the previous extension backup.")
            }
            if (destination.exists() && !destination.renameTo(backup)) {
                throw IOException("Could not back up the installed extension.")
            }
            try {
                val moved = temp.renameTo(destination)
                if (!moved) {
                    temp.copyTo(destination, overwrite = true)
                    temp.delete()
                }
                check(destination.setReadOnly()) {
                    "Could not mark the extension APK read-only."
                }
            } catch (error: Throwable) {
                destination.delete()
                restoreBackup(backup, destination)
                throw error
            }

            ExtensionRecord(
                packageName = packageName,
                name = name,
                versionName = info.versionName ?: "?",
                versionCode = info.longVersionCode,
                sha256 = newSha,
                certificateSha256 = certificate,
                entryClass = entry ?: DEFAULT_ENTRY,
                enabled = true,
                installedAt = System.currentTimeMillis(),
            )
        }

        val extension = try {
            loadLocked(draft)
        } catch (error: Throwable) {
            // Keep the extension that was already working, if any. The record
            // and loaded map were not touched yet, so they stay as they were.
            synchronized(lock) {
                destination.delete()
                if (backup.exists() && !restoreBackup(backup, destination)) {
                    Log.w(TAG, "Could not restore the previous APK for $packageName", error)
                }
            }
            throw when (error) {
                is CancellationException -> error
                is Error -> error
                else -> IllegalStateException(
                    error.message ?: error::class.simpleName
                        ?: "The extension could not be loaded.",
                    error,
                )
            }
        }

        val record = synchronized(lock) {
            val updated = draft.copy(
                entryClass = extension.entryClass,
                sourceNames = extension.sources.map { it.name },
                sourceIds = extension.sources.map { it.id.toString() },
                error = null,
            )
            loaded[packageName] = extension
            attempted += packageName
            replace(updated)
            save()
            backup.delete()
            updated
        }
        notifyChanged()
        return record
    }

    /** Marks [packageName] as in-flight/attempted and returns the record to load. */
    private fun claimForLoad(packageName: String): ExtensionRecord? = synchronized(lock) {
        val current = records.firstOrNull { it.packageName == packageName } ?: return null
        if (!current.enabled || loaded.containsKey(packageName) || packageName in attempted) {
            return null
        }
        attempted += packageName
        current
    }

    /**
     * Loads one claimed record off the lock, then applies the result under the
     * lock so a concurrent disable/remove wins over the stale result.
     */
    private fun loadAndApply(target: ExtensionRecord): ExtensionRecord? {
        val outcome = runCatching { loadLocked(target) }
        val result = synchronized(lock) {
            val current = records.firstOrNull { it.packageName == target.packageName }
            if (current == null) {
                loaded.remove(target.packageName)
                save()
                return@synchronized null
            }
            if (current != target) {
                // Another operation replaced, toggled or removed the record
                // while loading; its state wins over this stale result.
                return@synchronized current
            }
            outcome.fold(
                onSuccess = { extension ->
                    if (current.enabled) {
                        loaded[current.packageName] = extension
                        val updated = current.copy(
                            entryClass = extension.entryClass,
                            sourceNames = extension.sources.map { it.name },
                            sourceIds = extension.sources.map { it.id.toString() },
                            error = null,
                        )
                        if (updated != current) replace(updated)
                        updated
                    } else {
                        loaded.remove(current.packageName)
                        current
                    }
                },
                onFailure = { error ->
                    Log.w(TAG, "Extension ${current.packageName} failed to load", error)
                    loaded.remove(current.packageName)
                    if (!current.enabled) {
                        current
                    } else {
                        val failed = current.copy(
                            error = error.message ?: error::class.simpleName
                                ?: "The extension could not be loaded.",
                        )
                        replace(failed)
                        failed
                    }
                },
            ).also { save() }
        }
        notifyChanged()
        return result
    }

    private fun loadLocked(record: ExtensionRecord): LoadedExtension {
        val apk = apkFor(record.packageName)
        if (!apk.isFile) throw IOException("The extension APK is missing.")
        if (!sha256(apk).equals(record.sha256, ignoreCase = true)) {
            throw SecurityException("The extension APK changed after installation.")
        }
        val info = archiveInfo(apk)
            ?: throw IOException("The installed extension is not a valid APK.")
        val certificate = certificateSha256(info)
            ?: throw IOException("The installed extension is not signed.")
        if (!certificate.equals(record.certificateSha256, ignoreCase = true)) {
            throw SecurityException("The extension signing certificate changed after installation.")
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

    private fun archiveInfo(apk: File): PackageInfo? = runCatching {
        context.packageManager.getPackageArchiveInfo(
            apk.absolutePath,
            PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_META_DATA,
        )
    }.getOrNull()

    private fun certificateSha256(info: PackageInfo): String? {
        val signer = info.signingInfo?.apkContentsSigners?.firstOrNull() ?: return null
        return MessageDigest.getInstance("SHA-256")
            .digest(signer.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    private fun restoreBackup(backup: File, destination: File): Boolean {
        if (!backup.exists()) return true
        if (backup.renameTo(destination)) return true
        return runCatching {
            backup.copyTo(destination, overwrite = true)
            backup.delete()
            true
        }.getOrDefault(false)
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

    private fun notifyChanged() {
        runCatching { onChange() }.onFailure {
            Log.w(TAG, "Extension change listener failed", it)
        }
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
