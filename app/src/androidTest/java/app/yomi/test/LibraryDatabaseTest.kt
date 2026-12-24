package app.yomi.test

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.yomi.data.CategoryEntity
import app.yomi.data.ChapterEntity
import app.yomi.data.MIGRATION_1_2
import app.yomi.data.MIGRATION_2_3
import app.yomi.data.MIGRATION_3_4
import app.yomi.data.MangaCategoryEntity
import app.yomi.data.MangaEntity
import app.yomi.data.YomiDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryDatabaseTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val name = "m1-room-test.db"
    private var database: YomiDatabase? = null

    @Before
    fun prepare() {
        check(InstrumentationRegistry.getArguments().getString("ciDevice") == "true")
        context.deleteDatabase(name)
    }

    @After
    fun close() {
        database?.close()
        context.deleteDatabase(name)
    }

    private fun open(): YomiDatabase = Room.databaseBuilder(context, YomiDatabase::class.java, name)
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
        .build().also { database = it }

    private fun title(id: Long, inLibrary: Boolean = true) = MangaEntity(
        id, "local", "title-$id", "Title $id", null, null, null, inLibrary,
    )

    @Test
    fun aggregateIncludesEmptyTitlesAndExcludesUnlistedChapters() = runBlocking {
        val dao = open().dao()
        dao.upsertManga(title(1))
        dao.upsertManga(title(2))
        dao.upsertManga(title(3, inLibrary = false))
        dao.upsertChapters(listOf(
            ChapterEntity(1, "2", "الفصل ٢", 2f, read = true),
            ChapterEntity(1, "10", "Chapter 10", 10f),
            ChapterEntity(3, "2", "Unlisted", 2f, read = true),
        ))

        val entries = withTimeout(5_000) { dao.observeLibraryEntries().first() }
        assertEquals(listOf(1L, 2L), entries.map { it.manga.id })
        assertEquals(2, entries[0].totalChapters)
        assertEquals(1, entries[0].readChapters)
        assertEquals(0.5f, entries[0].progress, 0f)
        assertEquals(0, entries[1].totalChapters)
        assertEquals(0f, entries[1].progress, 0f)
    }

    @Test
    fun realProgressAndLibraryRemovalSurviveDatabaseReopen() = runBlocking {
        val db = open()
        val dao = db.dao()
        dao.upsertManga(title(1))
        dao.upsertChapters(listOf(ChapterEntity(1, "2", "الفصل ٢", 2f)))
        dao.markRead(1, "2", page = 1, total = 3, time = 100)
        assertEquals(0, dao.observeLibraryEntries().first().single().readChapters)
        dao.markRead(1, "2", page = 2, total = 3, time = 200)
        assertEquals(1, dao.observeLibraryEntries().first().single().readChapters)
        dao.setInLibrary(1, false)
        assertTrue(dao.observeLibraryEntries().first().isEmpty())
        db.close()

        val reopened = open().dao()
        assertFalse(requireNotNull(reopened.manga(1)).inLibrary)
        val chapter = reopened.chapters(1).single()
        assertTrue(chapter.read)
        assertEquals(2, chapter.lastPageRead)
        assertEquals(3, chapter.totalPages)
        reopened.setInLibrary(1, true)
        assertEquals(1f, reopened.observeLibraryEntries().first().single().progress, 0f)
    }

    @Test
    fun versionTwoLibraryAddsFavoriteOffAndKeepsProgress() = runBlocking {
        val schema = instrumentation.context.assets
            .open("app.yomi.data.YomiDatabase/2.json").bufferedReader().use { it.readText() }
        val old = JSONObject(schema).getJSONObject("database")
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { sqlite ->
            val entities = old.getJSONArray("entities")
            for (index in 0 until entities.length()) {
                val entity = entities.getJSONObject(index)
                val table = entity.getString("tableName")
                sqlite.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.optJSONArray("indices")
                if (indices != null) for (item in 0 until indices.length()) {
                    sqlite.execSQL(indices.getJSONObject(item).getString("createSql").replace("\${TABLE_NAME}", table))
                }
            }
            val setup = old.getJSONArray("setupQueries")
            for (index in 0 until setup.length()) sqlite.execSQL(setup.getString(index))
            sqlite.execSQL("INSERT INTO manga VALUES (1, 'local', 'two', 'V2 title', NULL, NULL, NULL, 1, 900, 100)")
            sqlite.execSQL("INSERT INTO chapter VALUES (1, '2', 'الفصل ٢', 2, 0, 4, 0, 800, 10)")
            sqlite.version = 2
        }

        val dao = open().dao()
        val entry = dao.observeLibraryEntries().first().single()
        assertEquals("V2 title", entry.manga.title)
        assertFalse(entry.manga.favorite)
        assertEquals(4, dao.chapters(1).single().lastPageRead)
        dao.setFavorite(1, true)
        assertTrue(requireNotNull(dao.manga(1)).favorite)
    }

    @Test
    fun versionThreeLibraryGainsCategoriesWithoutLosingProgress() = runBlocking {
        val schema = instrumentation.context.assets
            .open("app.yomi.data.YomiDatabase/3.json").bufferedReader().use { it.readText() }
        val old = JSONObject(schema).getJSONObject("database")
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { sqlite ->
            val entities = old.getJSONArray("entities")
            for (index in 0 until entities.length()) {
                val entity = entities.getJSONObject(index)
                val table = entity.getString("tableName")
                sqlite.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.optJSONArray("indices")
                if (indices != null) for (item in 0 until indices.length()) {
                    sqlite.execSQL(indices.getJSONObject(item).getString("createSql").replace("\${TABLE_NAME}", table))
                }
            }
            val setup = old.getJSONArray("setupQueries")
            for (index in 0 until setup.length()) sqlite.execSQL(setup.getString(index))
            sqlite.execSQL("INSERT INTO manga VALUES (1, 'local', 'three', 'V3 title', NULL, NULL, NULL, 1, 900, 100, 0)")
            sqlite.execSQL("INSERT INTO chapter VALUES (1, '2', 'الفصل ٢', 2, 0, 4, 0, 800, 10)")
            sqlite.version = 3
        }

        val dao = open().dao()
        val entry = dao.observeLibraryEntries().first().single()
        assertEquals("V3 title", entry.manga.title)
        assertEquals(4, dao.chapters(1).single().lastPageRead)
        assertTrue(dao.categories().isEmpty())
        val categoryId = dao.insertCategory(CategoryEntity(name = "Reading"))
        assertTrue(categoryId > 0L)
        dao.insertAssignments(listOf(MangaCategoryEntity(1, categoryId)))
        assertEquals("Reading", dao.categories().single().name)
        assertEquals(categoryId, dao.assignments().single().categoryId)
        dao.deleteCategory(categoryId)
        assertTrue(dao.assignments().isEmpty())
    }

    @Test
    fun versionOneLibraryMigratesWithoutLosingNamesOrProgress() = runBlocking {
        val schema = instrumentation.context.assets
            .open("app.yomi.data.YomiDatabase/1.json").bufferedReader().use { it.readText() }
        val old = JSONObject(schema).getJSONObject("database")
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { sqlite ->
            val entities = old.getJSONArray("entities")
            for (index in 0 until entities.length()) {
                val entity = entities.getJSONObject(index)
                val table = entity.getString("tableName")
                sqlite.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.optJSONArray("indices")
                if (indices != null) for (item in 0 until indices.length()) {
                    sqlite.execSQL(indices.getJSONObject(item).getString("createSql").replace("\${TABLE_NAME}", table))
                }
            }
            val setup = old.getJSONArray("setupQueries")
            for (index in 0 until setup.length()) sqlite.execSQL(setup.getString(index))
            sqlite.execSQL("INSERT INTO manga VALUES (1, 'local', 'legacy', 'عنوان 12', NULL, NULL, NULL, 1, 900, 100)")
            sqlite.execSQL("INSERT INTO chapter VALUES (1, '2', 'الفصل ٢', 2, 0, 4, 0)")
            sqlite.execSQL("INSERT INTO chapter VALUES (1, '10', 'Chapter 10', 10, 1, 9, 0)")
            sqlite.version = 1
        }

        val dao = open().dao()
        val entries = dao.observeLibraryEntries().first()
        assertEquals("عنوان 12", entries.single().manga.title)
        assertEquals(2, entries.single().totalChapters)
        assertEquals(1, entries.single().readChapters)
        val chapters = dao.chapters(1)
        assertEquals(listOf("الفصل ٢", "Chapter 10"), chapters.map { it.name })
        assertEquals(listOf(4, 9), chapters.map { it.lastPageRead })
        assertEquals(listOf(900L, 900L), chapters.map { it.lastReadAt })
        assertEquals(listOf(0, 0), chapters.map { it.totalPages })
    }
}
