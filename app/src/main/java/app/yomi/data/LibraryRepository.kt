package app.yomi.data

import kotlinx.coroutines.flow.Flow

/**
 * The single door to the catalogue. UI code never touches the DAO, so the storage
 * engine can change (Room now, something else later) without touching a screen.
 */
class LibraryRepository(private val dao: YomiDao) {

    fun observeLibrary(): Flow<List<MangaEntity>> = dao.observeLibrary()

    fun observeRecent(): Flow<List<MangaEntity>> = dao.observeRecent()

    fun observeHistory(): Flow<List<MangaEntity>> = dao.observeHistory()

    fun observeChapters(mangaId: Long): Flow<List<ChapterEntity>> = dao.observeChapters(mangaId)

    suspend fun manga(id: Long): MangaEntity? = dao.manga(id)

    suspend fun chapters(mangaId: Long): List<ChapterEntity> = dao.chapters(mangaId)

    /** True when the row is new; false when it already existed and was refreshed. */
    suspend fun saveManga(manga: MangaEntity): Boolean {
        val existing = dao.manga(manga.id)
        dao.upsertManga(manga.copy(addedAt = existing?.addedAt ?: manga.addedAt))
        return existing == null
    }

    suspend fun saveChapters(chapters: List<ChapterEntity>) = dao.upsertChapters(chapters)

    suspend fun setInLibrary(id: Long, inLibrary: Boolean) = dao.setInLibrary(id, inLibrary)

    suspend fun recordRead(mangaId: Long, chapterUrl: String, page: Int, total: Int) {
        dao.markRead(mangaId, chapterUrl, page, total)
        dao.touch(mangaId, System.currentTimeMillis())
    }
}
