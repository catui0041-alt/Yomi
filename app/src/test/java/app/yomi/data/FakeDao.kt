package app.yomi.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * In-memory stand-in for [YomiDao]; no Android runtime involved.
 *
 * Shared by the import and backup tests so both exercise the same persistence
 * semantics instead of two fakes that can drift apart.
 */
internal class FakeDao : YomiDao {

    val mangaRows = linkedMapOf<Long, MangaEntity>()
    val chapterRows = linkedMapOf<Pair<Long, String>, ChapterEntity>()
    private val libraryFlow = MutableStateFlow<List<MangaEntity>>(emptyList())
    private val chapterFlow = MutableStateFlow<List<ChapterEntity>>(emptyList())

    override fun observeLibrary(): Flow<List<MangaEntity>> = libraryFlow

    override fun observeRecent(): Flow<List<MangaEntity>> =
        libraryFlow.map { list -> list.filter { !it.inLibrary } }

    override fun observeHistory(): Flow<List<MangaEntity>> =
        libraryFlow.map { list -> list.filter { it.lastReadAt > 0 }.sortedByDescending { it.lastReadAt } }

    override suspend fun manga(id: Long): MangaEntity? = mangaRows[id]

    override fun observeChapters(mangaId: Long): Flow<List<ChapterEntity>> =
        chapterFlow.map { list -> list.filter { it.mangaId == mangaId } }

    override suspend fun chapters(mangaId: Long): List<ChapterEntity> =
        chapterRows.values.filter { it.mangaId == mangaId }.sortedBy { it.number }

    override suspend fun allManga(): List<MangaEntity> = mangaRows.values.toList()

    override suspend fun allChapters(): List<ChapterEntity> = chapterRows.values.toList()

    override suspend fun upsertManga(manga: MangaEntity) {
        mangaRows[manga.id] = manga
        libraryFlow.value = mangaRows.values.toList()
    }

    override suspend fun upsertChapters(chapters: List<ChapterEntity>) {
        chapters.forEach { chapterRows[it.mangaId to it.url] = it }
        chapterFlow.value = chapterRows.values.toList()
    }

    override suspend fun setInLibrary(id: Long, inLibrary: Boolean) {
        mangaRows[id]?.let { mangaRows[id] = it.copy(inLibrary = inLibrary) }
        libraryFlow.value = mangaRows.values.toList()
    }

    override suspend fun markRead(mangaId: Long, url: String, page: Int, total: Int) {
        val key = mangaId to url
        chapterRows[key]?.let {
            chapterRows[key] = it.copy(
                lastPageRead = page,
                read = it.read || page >= total - 1,
            )
        }
    }

    override suspend fun touch(id: Long, time: Long) {
        mangaRows[id]?.let { mangaRows[id] = it.copy(lastReadAt = time) }
    }
}
