package app.yomi.data

import kotlinx.coroutines.flow.Flow

/**
 * The single door to the catalogue. UI code never touches the DAO, so the storage
 * engine can change (Room now, something else later) without touching a screen.
 *
 * [transaction] defaults to running the block directly so pure unit tests do not
 * need a database; production passes Room's `withTransaction`. A restore touches
 * two tables and must not stop halfway.
 */
class LibraryRepository(
    private val dao: YomiDao,
    private val transaction: suspend (suspend () -> Unit) -> Unit = { block -> block() },
) {

    fun observeLibrary(): Flow<List<MangaEntity>> = dao.observeLibrary()

    fun observeLibraryEntries(): Flow<List<LibraryEntry>> = dao.observeLibraryEntries()

    /**
     * One keyset page of the shelf. Pass the last id of the previous page; a
     * non-positive limit returns nothing instead of asking SQLite for `LIMIT 0`
     * semantics by accident. Pages stay stable while titles are added or removed.
     */
    suspend fun libraryPage(afterId: Long = 0L, limit: Int = DEFAULT_PAGE_SIZE): List<LibraryEntry> {
        if (limit <= 0) return emptyList()
        return dao.libraryEntriesPage(afterId, limit.coerceAtMost(MAX_PAGE_SIZE))
    }

    companion object {
        const val DEFAULT_PAGE_SIZE = 60
        const val MAX_PAGE_SIZE = 500
    }

    fun observeRecent(): Flow<List<MangaEntity>> = dao.observeRecent()

    fun observeHistory(): Flow<List<MangaEntity>> = dao.observeHistory()

    fun observeContinue(limit: Int = 6): Flow<List<ContinueEntry>> = dao.observeContinue(limit)

    /** Unread chapters with an upload date, newest first, across the library. */
    fun observeUnreadChapters(): Flow<List<UnreadChapter>> = dao.observeUnreadChapters()

    fun observeCategories(): Flow<List<CategoryEntity>> = dao.observeCategories()

    fun observeAssignments(): Flow<List<MangaCategoryEntity>> = dao.observeAssignments()

    suspend fun categories(): List<CategoryEntity> = dao.categories()

    /**
     * Creates a category, or returns the existing one whose name differs only by
     * case. Trimming happens here so two screens cannot create "Reading" and
     * "Reading " as separate shelves.
     */
    suspend fun createCategory(rawName: String): Long {
        val name = rawName.trim()
        if (name.isEmpty()) return -1L
        val existing = dao.categories().firstOrNull { it.name.equals(name, ignoreCase = true) }
        if (existing != null) return existing.id
        val inserted = dao.insertCategory(CategoryEntity(name = name))
        if (inserted > 0L) return inserted
        return dao.categories().firstOrNull { it.name.equals(name, ignoreCase = true) }?.id ?: -1L
    }

    suspend fun renameCategory(id: Long, rawName: String): Boolean {
        val name = rawName.trim()
        if (name.isEmpty()) return false
        val all = dao.categories()
        val target = all.firstOrNull { it.id == id } ?: return false
        if (all.any { it.id != id && it.name.equals(name, ignoreCase = true) }) return false
        dao.updateCategory(id, name, target.hidden)
        return true
    }

    suspend fun setCategoryHidden(id: Long, hidden: Boolean) {
        val target = dao.categories().firstOrNull { it.id == id } ?: return
        dao.updateCategory(id, target.name, hidden)
    }

    suspend fun deleteCategory(id: Long) = dao.deleteCategory(id)

    suspend fun addToCategory(mangaIds: Collection<Long>, categoryId: Long) {
        if (mangaIds.isEmpty()) return
        dao.insertAssignments(mangaIds.map { MangaCategoryEntity(it, categoryId) })
    }

    suspend fun removeFromCategory(mangaIds: Collection<Long>, categoryId: Long) {
        if (mangaIds.isEmpty()) return
        dao.removeAssignments(categoryId, mangaIds.toList())
    }

    fun observeChapters(mangaId: Long): Flow<List<ChapterEntity>> = dao.observeChapters(mangaId)

    suspend fun manga(id: Long): MangaEntity? = dao.manga(id)

    suspend fun chapters(mangaId: Long): List<ChapterEntity> = dao.chapters(mangaId)

    /** True when the row is new; false when it already existed and was refreshed. */
    suspend fun saveManga(manga: MangaEntity): Boolean {
        val existing = dao.manga(manga.id)
        dao.upsertManga(
            manga.copy(
                // A refresh may bring better metadata, but it never erases a fact
                // the reader produced: history outranks a filename listing.
                addedAt = existing?.addedAt ?: manga.addedAt,
                lastReadAt = maxOf(existing?.lastReadAt ?: 0L, manga.lastReadAt),
                inLibrary = manga.inLibrary || existing?.inLibrary == true,
                // A rescan carries no favorite flag; the reader's choice wins.
                favorite = manga.favorite || existing?.favorite == true,
                coverUrl = manga.coverUrl ?: existing?.coverUrl,
                author = manga.author ?: existing?.author,
                description = manga.description ?: existing?.description,
            ),
        )
        return existing == null
    }

    /**
     * Refreshes chapter metadata while keeping everything the reader earned:
     * a re-scan must not reset `read` or send someone back to page 1.
     */
    suspend fun saveChapters(chapters: List<ChapterEntity>) {
        if (chapters.isEmpty()) return

        val earned = chapters.groupBy { it.mangaId }
            .flatMap { (id, _) -> dao.chapters(id) }
            .associateBy { it.mangaId to it.url }

        dao.upsertChapters(
            chapters.map { fresh ->
                val old = earned[fresh.mangaId to fresh.url] ?: return@map fresh
                fresh.copy(
                    read = old.read || fresh.read,
                    lastPageRead = maxOf(old.lastPageRead, fresh.lastPageRead),
                    // A rescan carries no reading time and no page count; keeping
                    // the old values is what stops "continue reading" from vanishing
                    // the next time the folder is scanned.
                    lastReadAt = maxOf(old.lastReadAt, fresh.lastReadAt),
                    totalPages = maxOf(old.totalPages, fresh.totalPages),
                    uploadedAt = maxOf(old.uploadedAt, fresh.uploadedAt),
                )
            },
        )
    }

    suspend fun setInLibrary(id: Long, inLibrary: Boolean) = dao.setInLibrary(id, inLibrary)

    suspend fun setFavorite(id: Long, favorite: Boolean) = dao.setFavorite(id, favorite)

    /** Manual chapter completion; leaves reading time alone because it is not a read. */
    suspend fun setChapterRead(mangaId: Long, chapterUrl: String, read: Boolean) {
        if (read) {
            dao.markChapterRead(mangaId, chapterUrl)
        } else {
            dao.markChapterUnread(mangaId, chapterUrl)
        }
    }

    suspend fun markAllChaptersRead(mangaId: Long) = dao.markAllChaptersRead(mangaId)

    suspend fun recordRead(mangaId: Long, chapterUrl: String, page: Int, total: Int) {
        val now = System.currentTimeMillis()
        dao.markRead(mangaId, chapterUrl, page, total, now)
        dao.touch(mangaId, now)
    }

    /** Everything needed to rebuild this library on another device. */
    suspend fun snapshot(): BackupSnapshot {
        val chapters = dao.allChapters().groupBy { it.mangaId }
        val categories = dao.categories()
        val categoryNames = categories.associate { it.id to it.name }
        val byManga = dao.assignments()
            .groupBy({ it.mangaId }, { categoryNames[it.categoryId] })
            .mapValues { (_, names) -> names.filterNotNull().distinct() }
        return BackupSnapshot(
            createdAt = System.currentTimeMillis(),
            categories = categories.map { BackupCategory(it.name, it.hidden) },
            titles = dao.allManga().map { manga ->
                BackupTitle(manga, chapters[manga.id].orEmpty(), byManga[manga.id].orEmpty())
            },
        )
    }

    /** What [backup] would change if restored now; reads only, never writes. */
    suspend fun previewRestore(backup: BackupSnapshot): BackupPreview =
        BackupCodec.preview(snapshot(), backup)

    /**
     * Restores a backup by merging it with what is here. See [BackupCodec.merge]
     * and [BackupCodec.mergeSnapshots] for the rules; nothing local is deleted,
     * progress never goes down, and categories are matched by name.
     */
    suspend fun restore(backup: BackupSnapshot): RestoreReport {
        val current = snapshot()
        val merged = BackupCodec.mergeSnapshots(current, backup)
        val incomingIds = backup.titles.map { it.manga.id }.toSet()
        val toWrite = merged.titles.filter { it.manga.id in incomingIds }
        val added = backup.titles.count { incoming -> current.titles.none { it.manga.id == incoming.manga.id } }
        var categoriesAdded = 0

        transaction {
            val existingByName = dao.categories().associateBy { it.name.lowercase() }
            val categoryIds = LinkedHashMap<String, Long>()
            merged.categories.forEach { category ->
                val key = category.name.lowercase()
                val existing = existingByName[key]
                if (existing != null) {
                    categoryIds[key] = existing.id
                    if (category.hidden && !existing.hidden) {
                        dao.updateCategory(existing.id, existing.name, hidden = true)
                    }
                } else {
                    val inserted = dao.insertCategory(
                        CategoryEntity(name = category.name, hidden = category.hidden),
                    )
                    val resolved = if (inserted > 0L) {
                        inserted
                    } else {
                        dao.categories()
                            .firstOrNull { it.name.equals(category.name, ignoreCase = true) }?.id
                    }
                    if (resolved != null && resolved > 0L) {
                        categoryIds[key] = resolved
                        categoriesAdded++
                    }
                }
            }
            toWrite.forEach { title ->
                dao.upsertManga(title.manga)
                if (title.chapters.isNotEmpty()) dao.upsertChapters(title.chapters)
                val wanted = title.categories.mapNotNull { name -> categoryIds[name.lowercase()] }
                if (wanted.isNotEmpty()) {
                    dao.insertAssignments(wanted.map { MangaCategoryEntity(title.manga.id, it) })
                }
            }
        }

        return RestoreReport(
            restored = backup.titles.size,
            added = added,
            updated = backup.titles.size - added,
            chapters = backup.titles.sumOf { it.chapters.size },
            categories = categoriesAdded,
        )
    }
}
