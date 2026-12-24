package app.yomi.source

/**
 * The contract every catalogue implements — a remote site, an extension, or a
 * folder on this device.
 *
 * It is intentionally small and suspend-only: everything here is I/O, and a
 * source that blocks a UI thread is a source that freezes the app. Adding a
 * method to this interface is a breaking change for every source, so it stays
 * this thin on purpose.
 */
interface Source {

    /** Stable machine id. Never localized, never shown as a title. */
    val id: String

    /** What a person sees in the source picker. */
    val name: String

    /** BCP-47-ish tag, or "local" for on-device shelves. */
    val language: String

    suspend fun popular(page: Int = 1): List<SManga>

    suspend fun search(query: String, page: Int = 1): List<SManga>

    /** Fills in fields the listing does not carry. Default: the listing is enough. */
    suspend fun details(manga: SManga): SManga = manga

    suspend fun chapters(manga: SManga): List<SChapter>

    suspend fun pages(chapter: SChapter): List<SPage>
}

/** One catalogue page, including whether another page exists after it. */
data class SMangaPage(
    val mangas: List<SManga>,
    val hasNextPage: Boolean,
)

/**
 * A source that can say whether its catalogue continues.
 *
 * Kept separate from [Source] so local shelves and older sources do not have to
 * invent an answer. The two list methods remain available and return this
 * page's titles; callers that show "load more" use the page methods directly.
 */
interface PagedSource : Source {

    suspend fun popularPage(page: Int = 1): SMangaPage

    suspend fun searchPage(query: String, page: Int = 1): SMangaPage

    override suspend fun popular(page: Int): List<SManga> = popularPage(page).mangas

    override suspend fun search(query: String, page: Int): List<SManga> =
        searchPage(query, page).mangas
}

/**
 * The pure model types moved to `:core:model` (R2). The aliases keep every
 * source implementation and caller on the names they already use, while the
 * data itself no longer lives in the source contract module.
 */
typealias SManga = app.yomi.model.Manga
typealias SChapter = app.yomi.model.Chapter
typealias SPage = app.yomi.model.Page

/** Kept for callers that still import the id helper from the source package. */
fun mangaId(sourceId: String, url: String): Long = app.yomi.model.mangaId(sourceId, url)

/**
 * Resolves a source by id, and lists what is installed.
 *
 * The list is supplied on every call rather than captured once: installing or
 * disabling an extension must be visible to the next screen without rebuilding
 * the object graph. Built-in sources still use the list constructor.
 */
class SourceRegistry(private val provider: () -> List<Source>) {

    constructor(sources: List<Source>) : this({ sources })

    fun byId(id: String): Source? = all().firstOrNull { it.id == id }

    fun all(): List<Source> = provider()
}
