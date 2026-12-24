package app.yomi.data

import androidx.room.Dao
import androidx.room.ColumnInfo
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * A work in the catalogue. `id` is derived from source + url, so the same title
 * reopened from the same source lands on the same row instead of duplicating.
 */
@Entity(tableName = "manga")
data class MangaEntity(
    @PrimaryKey val id: Long,
    val sourceId: String,
    val url: String,
    val title: String,
    val coverUrl: String?,
    val author: String?,
    val description: String?,
    val inLibrary: Boolean = false,
    val lastReadAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    /** Marked by the reader, not derived from progress. */
    @ColumnInfo(defaultValue = "0")
    val favorite: Boolean = false,
)

@Entity(
    tableName = "chapter",
    primaryKeys = ["mangaId", "url"],
    foreignKeys = [
        ForeignKey(
            entity = MangaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mangaId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("mangaId")],
)
data class ChapterEntity(
    val mangaId: Long,
    val url: String,
    val name: String,
    val number: Float,
    val read: Boolean = false,
    val lastPageRead: Int = 0,
    val uploadedAt: Long = 0L,
    /** When this chapter was last on screen. Orders "continue reading" honestly. */
    @ColumnInfo(defaultValue = "0")
    val lastReadAt: Long = 0L,
    /** Page count last reported by the source; 0 when it has never been opened. */
    @ColumnInfo(defaultValue = "0")
    val totalPages: Int = 0,
)

/**
 * A user-made shelf category. Hidden categories keep their titles out of the
 * default shelf until the reader asks to show them; hiding never deletes a row.
 */
@Entity(tableName = "category", indices = [Index(value = ["name"], unique = true)])
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    @ColumnInfo(defaultValue = "0")
    val hidden: Boolean = false,
)

/** Many-to-many membership between a title and a category. */
@Entity(
    tableName = "manga_category",
    primaryKeys = ["mangaId", "categoryId"],
    foreignKeys = [
        ForeignKey(
            entity = MangaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mangaId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("categoryId")],
)
data class MangaCategoryEntity(
    val mangaId: Long,
    val categoryId: Long,
)

/**
 * An unread chapter that carries an upload date, joined with its title. The
 * updates page groups these by title; local shelves without dates never appear.
 */
data class UnreadChapter(
    @Embedded val manga: MangaEntity,
    val chapterUrl: String,
    val chapterName: String,
    val uploadedAt: Long,
)

/**
 * One row for the "continue reading" rail: a title plus the chapter that was
 * actually open most recently.
 */
data class ContinueEntry(
    @Embedded val manga: MangaEntity,
    val chapterUrl: String,
    val chapterName: String,
    val page: Int,
    val totalPages: Int,
    val chapterRead: Boolean,
)

/** A library title plus the counts a shelf card needs to show progress and news. */
data class LibraryEntry(
    @Embedded val manga: MangaEntity,
    val totalChapters: Int,
    val readChapters: Int,
    /** Newest upload date the source reported; 0 when it reports none. */
    val latestChapterAt: Long = 0L,
) {
    /** 0..1, and safely 0 for a title with no chapters. */
    val progress: Float
        get() = if (totalChapters <= 0) {
            0f
        } else {
            (readChapters.toFloat() / totalChapters).coerceIn(0f, 1f)
        }

    /** A title with no chapters is not "unread"; it has nothing to read yet. */
    val unreadChapters: Int
        get() = (totalChapters - readChapters).coerceAtLeast(0)
}

@Dao
interface YomiDao {

    @Query("SELECT * FROM manga WHERE inLibrary = 1 ORDER BY title COLLATE NOCASE ASC")
    fun observeLibrary(): Flow<List<MangaEntity>>

    @Query(
        "SELECT m.*, COUNT(c.url) AS totalChapters, " +
            "COALESCE(SUM(CASE WHEN c.read = 1 THEN 1 ELSE 0 END), 0) AS readChapters, " +
            // A title with no chapters has no MAX, so the badge must read 0
            // rather than null; the shelf cannot tell no-chapters from unknown.
            "COALESCE(MAX(c.uploadedAt), 0) AS latestChapterAt " +
            "FROM manga m LEFT JOIN chapter c ON c.mangaId = m.id " +
            "WHERE m.inLibrary = 1 " +
            "GROUP BY m.id " +
            "ORDER BY m.title COLLATE NOCASE ASC",
    )
    fun observeLibraryEntries(): Flow<List<LibraryEntry>>

    /**
     * Keyset page of the shelf, ordered by the immutable row id.
     *
     * The caller passes the last id it saw as [afterId] (0 for the first page),
     * so a library of ten thousand titles is never loaded to draw one screen and
     * a row that arrives while paging cannot shift the next page's boundary.
     */
    @Query(
        "SELECT m.*, COUNT(c.url) AS totalChapters, " +
            "COALESCE(SUM(CASE WHEN c.read = 1 THEN 1 ELSE 0 END), 0) AS readChapters, " +
            "COALESCE(MAX(c.uploadedAt), 0) AS latestChapterAt " +
            "FROM manga m LEFT JOIN chapter c ON c.mangaId = m.id " +
            "WHERE m.inLibrary = 1 AND m.id > :afterId " +
            "GROUP BY m.id " +
            "ORDER BY m.id ASC " +
            "LIMIT :limit",
    )
    suspend fun libraryEntriesPage(afterId: Long, limit: Int): List<LibraryEntry>

    @Query("SELECT * FROM category ORDER BY name COLLATE NOCASE ASC")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM category ORDER BY name COLLATE NOCASE ASC")
    suspend fun categories(): List<CategoryEntity>

    @Query("SELECT * FROM manga_category")
    fun observeAssignments(): Flow<List<MangaCategoryEntity>>

    @Query("SELECT * FROM manga_category")
    suspend fun assignments(): List<MangaCategoryEntity>

    /** Returns the new row id, or -1 when a category with that exact name exists. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCategory(category: CategoryEntity): Long

    @Query("UPDATE category SET name = :name, hidden = :hidden WHERE id = :id")
    suspend fun updateCategory(id: Long, name: String, hidden: Boolean)

    @Query("DELETE FROM category WHERE id = :id")
    suspend fun deleteCategory(id: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAssignments(entries: List<MangaCategoryEntity>)

    @Query("DELETE FROM manga_category WHERE categoryId = :categoryId AND mangaId IN (:mangaIds)")
    suspend fun removeAssignments(categoryId: Long, mangaIds: List<Long>)

    @Query("DELETE FROM manga_category WHERE mangaId = :mangaId")
    suspend fun clearAssignments(mangaId: Long)

    @Query("SELECT * FROM manga WHERE id = :id")
    suspend fun manga(id: Long): MangaEntity?

    @Query("SELECT * FROM chapter WHERE mangaId = :mangaId ORDER BY number ASC")
    fun observeChapters(mangaId: Long): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapter WHERE mangaId = :mangaId ORDER BY number ASC")
    suspend fun chapters(mangaId: Long): List<ChapterEntity>

    @Upsert
    suspend fun upsertManga(manga: MangaEntity)

    @Upsert
    suspend fun upsertChapters(chapters: List<ChapterEntity>)

    @Query("UPDATE manga SET inLibrary = :inLibrary WHERE id = :id")
    suspend fun setInLibrary(id: Long, inLibrary: Boolean)

    @Query("UPDATE manga SET favorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    /**
     * Manual completion uses the page count the source last reported. Without it
     * this only flips [read], because inventing a page number would be a lie the
     * reader would then try to resume from.
     */
    @Query(
        "UPDATE chapter SET read = 1, " +
            "lastPageRead = CASE WHEN totalPages > 0 THEN totalPages - 1 ELSE lastPageRead END " +
            "WHERE mangaId = :mangaId AND url = :url",
    )
    suspend fun markChapterRead(mangaId: Long, url: String)

    @Query(
        "UPDATE chapter SET read = 0, lastPageRead = 0 " +
            "WHERE mangaId = :mangaId AND url = :url",
    )
    suspend fun markChapterUnread(mangaId: Long, url: String)

    @Query(
        "UPDATE chapter SET read = 1, " +
            "lastPageRead = CASE WHEN totalPages > 0 THEN totalPages - 1 ELSE lastPageRead END " +
            "WHERE mangaId = :mangaId",
    )
    suspend fun markAllChaptersRead(mangaId: Long)

    /**
     * Saves progress; marks the chapter read only once the last page is reached.
     * Progress and completion are separate facts, and conflating them loses the
     * "resume at page 12" promise on every chapter a reader opens and closes.
     */
    @Query(
        "UPDATE chapter SET lastPageRead = :page, totalPages = :total, " +
            "lastReadAt = :time, " +
            "read = CASE WHEN :total > 0 AND :page >= :total - 1 THEN 1 ELSE read END " +
            "WHERE mangaId = :mangaId AND url = :url",
    )
    suspend fun markRead(mangaId: Long, url: String, page: Int, total: Int, time: Long)

    @Query("UPDATE manga SET lastReadAt = :time WHERE id = :id")
    suspend fun touch(id: Long, time: Long)

    /** Every row, including titles that left the library: history is part of a backup. */
    @Query("SELECT * FROM manga ORDER BY id ASC")
    suspend fun allManga(): List<MangaEntity>

    @Query("SELECT * FROM chapter ORDER BY mangaId ASC, number ASC")
    suspend fun allChapters(): List<ChapterEntity>

    @Query(
        "SELECT m.*, c.url AS chapterUrl, c.name AS chapterName, c.uploadedAt AS uploadedAt " +
            "FROM manga m JOIN chapter c ON c.mangaId = m.id " +
            "WHERE m.inLibrary = 1 AND c.read = 0 AND c.uploadedAt > 0 " +
            "ORDER BY c.uploadedAt DESC, m.title COLLATE NOCASE ASC",
    )
    fun observeUnreadChapters(): Flow<List<UnreadChapter>>

    @Query("SELECT * FROM manga WHERE inLibrary = 0 ORDER BY addedAt DESC LIMIT 30")
    fun observeRecent(): Flow<List<MangaEntity>>

    /** Reading history is about time spent, not shelf membership. */
    @Query("SELECT * FROM manga WHERE lastReadAt > 0 ORDER BY lastReadAt DESC LIMIT 50")
    fun observeHistory(): Flow<List<MangaEntity>>

    /**
     * The chapter a person actually had open, newest first. A title can have a
     * hundred chapters; picking the highest number with any progress would send
     * someone who re-read chapter 2 back to chapter 50.
     */
    @Query(
        "SELECT m.*, c.url AS chapterUrl, c.name AS chapterName, " +
            "c.lastPageRead AS page, c.totalPages AS totalPages, " +
            "c.read AS chapterRead " +
            "FROM manga m JOIN chapter c ON c.mangaId = m.id " +
            "WHERE m.lastReadAt > 0 AND c.url = (" +
            "SELECT c2.url FROM chapter c2 WHERE c2.mangaId = m.id " +
            "AND c2.lastReadAt > 0 " +
            "ORDER BY c2.lastReadAt DESC, c2.number DESC LIMIT 1" +
            ") ORDER BY m.lastReadAt DESC LIMIT :limit",
    )
    fun observeContinue(limit: Int): Flow<List<ContinueEntry>>
}

@Database(
    entities = [MangaEntity::class, ChapterEntity::class, CategoryEntity::class, MangaCategoryEntity::class],
    version = 4,
)
abstract class YomiDatabase : RoomDatabase() {
    abstract fun dao(): YomiDao
}
