package app.yomi.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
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
)

@Dao
interface YomiDao {

    @Query("SELECT * FROM manga WHERE inLibrary = 1 ORDER BY title COLLATE NOCASE ASC")
    fun observeLibrary(): Flow<List<MangaEntity>>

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

    /**
     * Saves progress; marks the chapter read only once the last page is reached.
     * Progress and completion are separate facts, and conflating them loses the
     * "resume at page 12" promise on every chapter a reader opens and closes.
     */
    @Query(
        "UPDATE chapter SET lastPageRead = :page, " +
            "read = CASE WHEN :page >= :total - 1 THEN 1 ELSE read END " +
            "WHERE mangaId = :mangaId AND url = :url",
    )
    suspend fun markRead(mangaId: Long, url: String, page: Int, total: Int)

    @Query("UPDATE manga SET lastReadAt = :time WHERE id = :id")
    suspend fun touch(id: Long, time: Long)

    /** Every row, including titles that left the library: history is part of a backup. */
    @Query("SELECT * FROM manga ORDER BY id ASC")
    suspend fun allManga(): List<MangaEntity>

    @Query("SELECT * FROM chapter ORDER BY mangaId ASC, number ASC")
    suspend fun allChapters(): List<ChapterEntity>

    @Query("SELECT * FROM manga WHERE inLibrary = 0 ORDER BY addedAt DESC LIMIT 30")
    fun observeRecent(): Flow<List<MangaEntity>>

    /** Reading history is about time spent, not shelf membership. */
    @Query("SELECT * FROM manga WHERE lastReadAt > 0 ORDER BY lastReadAt DESC LIMIT 50")
    fun observeHistory(): Flow<List<MangaEntity>>
}

@Database(entities = [MangaEntity::class, ChapterEntity::class], version = 1)
abstract class YomiDatabase : RoomDatabase() {
    abstract fun dao(): YomiDao
}
