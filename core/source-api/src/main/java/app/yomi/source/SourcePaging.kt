package app.yomi.source

/**
 * Reads one catalogue page, using the paged contract when the source supports
 * it and treating a legacy source as a single, final page.
 */
suspend fun Source.listing(query: String, page: Int = 1): SMangaPage {
    val paged = this as? PagedSource
        ?: return SMangaPage(
            mangas = if (query.isBlank()) popular(page) else search(query, page),
            hasNextPage = false,
        )
    return if (query.isBlank()) paged.popularPage(page) else paged.searchPage(query, page)
}

/**
 * Titles accumulated while browsing one query, page by page.
 *
 * Pure on purpose: the screen owns loading, errors and cancellation. A source
 * may repeat a title across page boundaries, so URLs are deduplicated before
 * appending and the existing order is preserved. [nextPage] never moves
 * backwards, even if an older page is appended again after a retry.
 */
data class SourceFeed(
    val mangas: List<SManga> = emptyList(),
    val nextPage: Int = 1,
    val hasNextPage: Boolean = false,
) {
    fun append(page: SMangaPage, requestedPage: Int = nextPage): SourceFeed {
        val seen = mangas.mapTo(HashSet(mangas.size)) { it.url }
        val fresh = page.mangas.filter { seen.add(it.url) }
        return SourceFeed(
            mangas = mangas + fresh,
            nextPage = maxOf(nextPage, requestedPage + 1),
            hasNextPage = page.hasNextPage,
        )
    }
}
