package app.yomi.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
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
    val categoryRows = linkedMapOf<Long, CategoryEntity>()
    val assignmentRows = mutableSetOf<MangaCategoryEntity>()
    private var nextCategoryId = 1L
    private val libraryFlow = MutableStateFlow<List<MangaEntity>>(emptyList())
    private val chapterFlow = MutableStateFlow<List<ChapterEntity>>(emptyList())
    private val categoryFlow = MutableStateFlow<List<CategoryEntity>>(emptyList())
    private val assignmentFlow = MutableStateFlow<List<MangaCategoryEntity>>(emptyList())

    override fun observeLibrary(): Flow<List<MangaEntity>> = libraryFlow

    override fun observeLibraryEntries(): Flow<List<LibraryEntry>> =
        combine(libraryFlow, chapterFlow) { mangas, chapters ->
            mangas.filter { it.inLibrary }.map { manga ->
                val own = chapters.filter { it.mangaId == manga.id }
                LibraryEntry(
                    manga = manga,
                    totalChapters = own.size,
                    readChapters = own.count { it.read },
                )
            }
        }

    override fun observeCategories(): Flow<List<CategoryEntity>> = categoryFlow

    override suspend fun categories(): List<CategoryEntity> =
        categoryRows.values.sortedBy { it.name.lowercase() }

    override fun observeAssignments(): Flow<List<MangaCategoryEntity>> = assignmentFlow

    override suspend fun assignments(): List<MangaCategoryEntity> = assignmentFlow.value

    override suspend fun insertCategory(category: CategoryEntity): Long {
        if (categoryRows.values.any { it.name == category.name }) return -1L
        val id = if (category.id > 0L) category.id else nextCategoryId++
        categoryRows[id] = category.copy(id = id)
        categoryFlow.value = categoryRows.values.toList()
        return id
    }

    override suspend fun updateCategory(id: Long, name: String, hidden: Boolean) {
        categoryRows[id]?.let {
            categoryRows[id] = it.copy(name = name, hidden = hidden)
            categoryFlow.value = categoryRows.values.toList()
        }
    }

    override suspend fun deleteCategory(id: Long) {
        categoryRows.remove(id)
        categoryFlow.value = categoryRows.values.toList()
        assignmentRows.removeAll { it.categoryId == id }
        assignmentFlow.value = assignmentRows.toList()
    }

    override suspend fun insertAssignments(entries: List<MangaCategoryEntity>) {
        assignmentRows.addAll(entries)
        assignmentFlow.value = assignmentRows.toList()
    }

    override suspend fun removeAssignments(categoryId: Long, mangaIds: List<Long>) {
        val wanted = mangaIds.toSet()
        assignmentRows.removeAll { it.categoryId == categoryId && it.mangaId in wanted }
        assignmentFlow.value = assignmentRows.toList()
    }

    override suspend fun clearAssignments(mangaId: Long) {
        assignmentRows.removeAll { it.mangaId == mangaId }
        assignmentFlow.value = assignmentRows.toList()
    }

    override suspend fun libraryEntriesPage(afterId: Long, limit: Int): List<LibraryEntry> =
        mangaRows.values
            .filter { it.inLibrary && it.id > afterId }
            .sortedBy { it.id }
            .take(limit)
            .map { manga ->
                val own = chapterRows.values.filter { it.mangaId == manga.id }
                LibraryEntry(
                    manga = manga,
                    totalChapters = own.size,
                    readChapters = own.count { it.read },
                )
            }

    override fun observeUnreadChapters(): Flow<List<UnreadChapter>> =
        combine(libraryFlow, chapterFlow) { mangas, chapters ->
            chapters.filter { !it.read && it.uploadedAt > 0L }
                .mapNotNull { chapter ->
                    val manga = mangas.firstOrNull { it.id == chapter.mangaId && it.inLibrary }
                        ?: return@mapNotNull null
                    UnreadChapter(manga, chapter.url, chapter.name, chapter.uploadedAt)
                }
                .sortedWith(
                    compareByDescending<UnreadChapter> { it.uploadedAt }
                        .thenBy { it.manga.title.lowercase() },
                )
        }

    override fun observeRecent(): Flow<List<MangaEntity>> =
        libraryFlow.map { list -> list.filter { !it.inLibrary } }

    override fun observeHistory(): Flow<List<MangaEntity>> =
        libraryFlow.map { list -> list.filter { it.lastReadAt > 0 }.sortedByDescending { it.lastReadAt } }

    override fun observeContinue(limit: Int): Flow<List<ContinueEntry>> =
        chapterFlow.map { chapters ->
            mangaRows.values
                .filter { it.lastReadAt > 0 }
                .sortedByDescending { it.lastReadAt }
                .mapNotNull { manga ->
                    val chapter = chapters
                        .filter { it.mangaId == manga.id && it.lastReadAt > 0 }
                        .maxWithOrNull(compareBy<ChapterEntity> { it.lastReadAt }.thenBy { it.number })
                        ?: return@mapNotNull null
                    ContinueEntry(
                        manga = manga,
                        chapterUrl = chapter.url,
                        chapterName = chapter.name,
                        page = chapter.lastPageRead,
                        totalPages = chapter.totalPages,
                        chapterRead = chapter.read,
                    )
                }
                .take(limit)
        }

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

    override suspend fun setFavorite(id: Long, favorite: Boolean) {
        mangaRows[id]?.let { mangaRows[id] = it.copy(favorite = favorite) }
        libraryFlow.value = mangaRows.values.toList()
    }

    override suspend fun markChapterRead(mangaId: Long, url: String) {
        val key = mangaId to url
        chapterRows[key]?.let { chapter ->
            chapterRows[key] = chapter.copy(
                read = true,
                lastPageRead = if (chapter.totalPages > 0) {
                    chapter.totalPages - 1
                } else {
                    chapter.lastPageRead
                },
            )
            chapterFlow.value = chapterRows.values.toList()
        }
    }

    override suspend fun markChapterUnread(mangaId: Long, url: String) {
        val key = mangaId to url
        chapterRows[key]?.let {
            chapterRows[key] = it.copy(read = false, lastPageRead = 0)
            chapterFlow.value = chapterRows.values.toList()
        }
    }

    override suspend fun markAllChaptersRead(mangaId: Long) {
        chapterRows.keys.toList().forEach { key ->
            if (key.first == mangaId) {
                val chapter = chapterRows.getValue(key)
                chapterRows[key] = chapter.copy(
                    read = true,
                    lastPageRead = if (chapter.totalPages > 0) {
                        chapter.totalPages - 1
                    } else {
                        chapter.lastPageRead
                    },
                )
            }
        }
        chapterFlow.value = chapterRows.values.toList()
    }

    override suspend fun markRead(mangaId: Long, url: String, page: Int, total: Int, time: Long) {
        val key = mangaId to url
        chapterRows[key]?.let {
            chapterRows[key] = it.copy(
                lastPageRead = page,
                totalPages = total,
                lastReadAt = time,
                read = it.read || (total > 0 && page >= total - 1),
            )
            chapterFlow.value = chapterRows.values.toList()
        }
    }

    override suspend fun touch(id: Long, time: Long) {
        mangaRows[id]?.let {
            mangaRows[id] = it.copy(lastReadAt = time)
            libraryFlow.value = mangaRows.values.toList()
        }
    }
}
