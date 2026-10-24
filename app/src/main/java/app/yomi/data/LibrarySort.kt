package app.yomi.data

/** How the library grid is ordered. Labels are user-facing, not enum names. */
enum class LibrarySort(val label: String) {
    Title("Title"),
    RecentlyRead("Recently read"),
    RecentlyAdded("Recently added"),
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

private val TITLE_ORDER: Comparator<MangaEntity> =
    compareBy(String.CASE_INSENSITIVE_ORDER) { manga -> manga.title }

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
