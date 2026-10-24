package app.yomi

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import app.yomi.data.AppearanceSettingsStore
import app.yomi.data.LibraryRepository
import app.yomi.data.MIGRATION_1_2
import app.yomi.data.MIGRATION_2_3
import app.yomi.data.ReaderSettingsStore
import app.yomi.data.YomiDatabase
import app.yomi.source.SourceRegistry
import app.yomi.source.demo.DemoSource
import app.yomi.source.local.LocalSource
import app.yomi.source.local.ShelfLocation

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
    private var appearanceSettingsStore: AppearanceSettingsStore? = null
    private var shelfLocationStore: ShelfLocation? = null
    private var demoSource: DemoSource? = null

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
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
            .build()
        val shelfLocation = ShelfLocation(appContext)
        shelfLocationStore = shelfLocation
        val local = LocalSource(appContext, shelfLocation)
        localSource = local
        val demo = DemoSource(appContext)
        demoSource = demo
        registry = SourceRegistry(listOf(local, demo))
        // Read before the first frame: a saved RTL chapter must not flash LTR.
        readerSettingsStore = ReaderSettingsStore(appContext)
        appearanceSettingsStore = AppearanceSettingsStore(appContext)
    }

    fun local(): LocalSource = requireNotNull(localSource) { "Graph not initialised" }

    fun demo(): DemoSource = requireNotNull(demoSource) { "Graph not initialised" }

    fun sources(): SourceRegistry = requireNotNull(registry) { "Graph not initialised" }

    val readerSettings: ReaderSettingsStore
        get() = requireNotNull(readerSettingsStore) { "Graph not initialised" }

    val appearanceSettings: AppearanceSettingsStore
        get() = requireNotNull(appearanceSettingsStore) { "Graph not initialised" }

    val shelfLocation: ShelfLocation
        get() = requireNotNull(shelfLocationStore) { "Graph not initialised" }
}
