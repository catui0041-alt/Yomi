package app.yomi.data

/** How the library is ordered. Visible labels live in string resources, not here. */
enum class LibrarySort {
    Title,
    RecentlyRead,
    RecentlyAdded,
}

/** How the shelf is narrowed. Labels live in resources, like [LibrarySort]. */
enum class LibraryFilter {
    All,
    Unread,
    Favorites,
}

/**
 * Sorting lives outside the screen so it can be tested and reused by a future
 * search screen. Every mode falls back to title order for ties: two titles added
 * in the same second must not swap places between recompositions.
 */
fun sortLibrary(items: List<MangaEntity>, sort: LibrarySort): List<MangaEntity> =
    when (sort) {
        LibrarySort.Title -> items.sortedWith(TITLE_ORDER)
        LibrarySort.RecentlyRead -> items.sortedWith(
            compareByDescending<MangaEntity> { it.lastReadAt }.then(TITLE_ORDER),
        )

        LibrarySort.RecentlyAdded -> items.sortedWith(
            compareByDescending<MangaEntity> { it.addedAt }.then(TITLE_ORDER),
        )
    }

/** The same ordering for shelf rows that also carry chapter counts. */
fun sortLibraryEntries(items: List<LibraryEntry>, sort: LibrarySort): List<LibraryEntry> =
    when (sort) {
        LibrarySort.Title -> items.sortedWith(ENTRY_TITLE_ORDER)
        LibrarySort.RecentlyRead -> items.sortedWith(
            compareByDescending<LibraryEntry> { it.manga.lastReadAt }.then(ENTRY_TITLE_ORDER),
        )

        LibrarySort.RecentlyAdded -> items.sortedWith(
            compareByDescending<LibraryEntry> { it.manga.addedAt }.then(ENTRY_TITLE_ORDER),
        )
    }

private val TITLE_ORDER: Comparator<MangaEntity> =
    compareBy(String.CASE_INSENSITIVE_ORDER) { manga -> manga.title }

private val ENTRY_TITLE_ORDER: Comparator<LibraryEntry> =
    compareBy(String.CASE_INSENSITIVE_ORDER) { entry -> entry.manga.title }

/**
 * Narrows the visible shelf without touching the database.
 *
 * Search is about recognition, not query syntax: title and author, case-insensitive,
 * with the same trim a person expects from a search box. A blank query is not a
 * filter, so opening and closing search never changes the shelf.
 */
fun searchLibrary(items: List<MangaEntity>, query: String): List<MangaEntity> {
    val needle = query.trim()
    if (needle.isEmpty()) return items
    return items.filter { manga ->
        manga.title.contains(needle, ignoreCase = true) ||
            manga.author?.contains(needle, ignoreCase = true) == true
    }
}

/**
 * Narrows the shelf without touching storage.
 *
 * "Unread" means at least one unread chapter; a title with no chapters is not
 * unread, it has nothing to read yet. Favorites are explicitly marked by the
 * reader, never inferred from reading progress.
 */
fun filterLibraryEntries(items: List<LibraryEntry>, filter: LibraryFilter): List<LibraryEntry> =
    when (filter) {
        LibraryFilter.All -> items
        LibraryFilter.Unread -> items.filter { it.unreadChapters > 0 }
        LibraryFilter.Favorites -> items.filter { it.manga.favorite }
    }

/** The shelf-row equivalent of [searchLibrary]. */
fun searchLibraryEntries(items: List<LibraryEntry>, query: String): List<LibraryEntry> {
    val needle = query.trim()
    if (needle.isEmpty()) return items
    return items.filter { entry ->
        entry.manga.title.contains(needle, ignoreCase = true) ||
            entry.manga.author?.contains(needle, ignoreCase = true) == true
    }
}

/**
 * Narrows the shelf to one source without touching storage.
 *
 * A null [sourceId] means "every source", so clearing the filter is the same
 * call as never setting it. The comparison is exact: source ids are stable
 * machine keys, not display names, and a renamed extension must not move titles
 * into another source's shelf.
 */
fun filterLibraryEntriesBySource(
    items: List<LibraryEntry>,
    sourceId: String?,
): List<LibraryEntry> =
    if (sourceId == null) items else items.filter { it.manga.sourceId == sourceId }
