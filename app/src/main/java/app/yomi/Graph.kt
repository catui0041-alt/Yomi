package app.yomi

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import app.yomi.data.AppearanceSettingsStore
import app.yomi.data.ChapterNewsStore
import app.yomi.data.LibraryRepository
import app.yomi.data.LibraryUpdater
import app.yomi.data.MIGRATION_1_2
import app.yomi.data.MIGRATION_2_3
import app.yomi.data.MIGRATION_3_4
import app.yomi.data.ReaderSettingsStore
import app.yomi.data.YomiDatabase
import app.yomi.download.DownloadCoordinator
import app.yomi.download.DownloadEngine
import app.yomi.download.DownloadManager
import app.yomi.download.FileChapterStorage
import app.yomi.download.HttpPageFetcher
import app.yomi.source.Source
import app.yomi.source.SourceRegistry
import app.yomi.source.demo.DemoSource
import app.yomi.source.local.LocalSource
import app.yomi.source.mihon.MihonSource
import app.yomi.extensions.ExtensionManager
import app.yomi.extensions.MihonHost
import app.yomi.source.local.ShelfLocation
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Manual dependency container, initialised once from [YomiApplication].
 *
 * A DI framework earns its place at hundreds of bindings; at this size it would
 * add a compiler plugin and a build step to hide nine lines. Swapping it in later
 * touches this file only.
 */
object Graph {

    private var database: YomiDatabase? = null
    private var localSource: LocalSource? = null
    private var registry: SourceRegistry? = null
    private var readerSettingsStore: ReaderSettingsStore? = null
    private var chapterNewsStore: ChapterNewsStore? = null
    private var appearanceSettingsStore: AppearanceSettingsStore? = null
    private var shelfLocationStore: ShelfLocation? = null
    private var demoSource: DemoSource? = null
    private var extensionManager: ExtensionManager? = null
    private var chapterStorage: FileChapterStorage? = null
    private var downloadCoordinator: DownloadCoordinator? = null
    private var downloadManager: DownloadManager? = null

    private val mutableExtensionRevision = MutableStateFlow(0)

    /** Incremented on every extension load/install/toggle/remove so screens can recompose. */
    val extensionRevision: StateFlow<Int> = mutableExtensionRevision.asStateFlow()

    private fun bumpExtensionRevision() {
        mutableExtensionRevision.update { it + 1 }
    }

    val library: LibraryRepository
        get() {
            val db = requireNotNull(database) { "Graph.init() must run before the UI" }
            return cache ?: LibraryRepository(
                dao = db.dao(),
                transaction = { block -> db.withTransaction { block() } },
            ).also { cache = it }
        }

    private var cache: LibraryRepository? = null

    fun init(context: Context) {
        if (database != null) return
        val appContext = context.applicationContext
        database = Room.databaseBuilder(appContext, YomiDatabase::class.java, "yomi.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build()
        val shelfLocation = ShelfLocation(appContext)
        shelfLocationStore = shelfLocation
        val local = LocalSource(appContext, shelfLocation)
        localSource = local
        val demo = DemoSource(appContext)
        demoSource = demo
        // Injekt bindings and the OkHttp stack must exist before a single
        // extension class is initialised.
        MihonHost.install(appContext as Application)
        val extensions = ExtensionManager(appContext) { bumpExtensionRevision() }
        extensionManager = extensions
        registry = SourceRegistry {
            buildList {
                add(local)
                add(demo)
                addAll(extensionSources())
            }
        }
        // Dex loading starts now on IO; the UI reads only already-loaded
        // sources and re-derives them when the revision advances.
        extensions.start()
        // Downloads live in the app's own storage: no permission prompt, no SAF
        // grant to lose, and the files disappear with the app rather than
        // scattering into someone's pictures folder.
        chapterStorage = FileChapterStorage(File(appContext.filesDir, "downloads"))
        // Read before the first frame: a saved RTL chapter must not flash LTR.
        readerSettingsStore = ReaderSettingsStore(appContext)
        appearanceSettingsStore = AppearanceSettingsStore(appContext)
        chapterNewsStore = ChapterNewsStore(appContext)
    }

    /** Source-to-repository chapter refresh used by the shelf and updates page. */
    val updater: LibraryUpdater
        get() = LibraryUpdater(sources(), library)

    fun local(): LocalSource = requireNotNull(localSource) { "Graph not initialised" }

    fun demo(): DemoSource = requireNotNull(demoSource) { "Graph not initialised" }

    fun sources(): SourceRegistry = requireNotNull(registry) { "Graph not initialised" }

    fun extensions(): ExtensionManager =
        requireNotNull(extensionManager) { "Graph not initialised" }

    /**
     * Loaded extensions are wrapped on demand. The adapter is a thin stateless
     * bridge, so a fresh wrapper after enable/disable is cheaper than a cache
     * that could hand out a source from an APK the user just removed.
     */
    private fun extensionSources(): List<Source> =
        extensionManager?.sources().orEmpty().map { MihonSource(it) }

    val downloads: FileChapterStorage
        get() = requireNotNull(chapterStorage) { "Graph not initialised" }

    /** Built on first use: the fetcher opens no connection until asked to. */
    val downloader: DownloadCoordinator
        get() {
            val existing = downloadCoordinator
            if (existing != null) return existing
            return DownloadCoordinator(
                sources = { sources() },
                engine = DownloadEngine(
                    fetcher = HttpPageFetcher(),
                    storage = downloads,
                ),
            ).also { downloadCoordinator = it }
        }

    /**
     * One queue for the whole app, created on first use and never rebuilt:
     * a second manager would run a second set of jobs against the same folder.
     */
    val downloaderQueue: DownloadManager
        get() {
            val existing = downloadManager
            if (existing != null) return existing
            val files = requireNotNull(chapterStorage) { "Graph not initialised" }
            return DownloadManager(
                downloader = downloader,
                queueFile = File(files.rootDirectory(), "queue.txt"),
            ).also { downloadManager = it }
        }

    val readerSettings: ReaderSettingsStore
        get() = requireNotNull(readerSettingsStore) { "Graph not initialised" }

    val appearanceSettings: AppearanceSettingsStore
        get() = requireNotNull(appearanceSettingsStore) { "Graph not initialised" }

    val chapterNews: ChapterNewsStore
        get() = requireNotNull(chapterNewsStore) { "Graph not initialised" }

    val shelfLocation: ShelfLocation
        get() = requireNotNull(shelfLocationStore) { "Graph not initialised" }
}
