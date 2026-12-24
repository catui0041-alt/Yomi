package app.yomi.model

/**
 * Pure catalogue models. No Android type may enter this module: the source
 * contract, the domain policies and their JVM tests all share these shapes.
 *
 * The source layer knows them as `SManga`, `SChapter` and `SPage`; those names
 * are type aliases in `:core:source-api` so no existing source changes its
 * imports while the actual data lives here.
 */
data class Manga(
    val url: String,
    val title: String,
    val author: String? = null,
    val description: String? = null,
    val coverUrl: String? = null,
)

data class Chapter(
    val url: String,
    val name: String,
    val number: Float,
    val uploadedAt: Long = 0L,
)

/** One readable page. [url] is anything an image loader can resolve. */
data class Page(
    val index: Int,
    val url: String,
)

/**
 * Stable 64-bit row id for a title.
 *
 * FNV-1a instead of [String.hashCode]: the latter is 32 bits, so a library of a
 * few thousand titles starts colliding, and a collision here silently merges two
 * different works into one row. The escape is a real NUL separator between the
 * two halves, so no pair of ids and URLs can produce the same key by moving a
 * space or a colon across the boundary.
 */
fun mangaId(sourceId: String, url: String): Long {
    var hash = -0x340d631b7bdddcdbL
    val key = "$sourceId\u0000$url"
    for (char in key) {
        hash = hash xor char.code.toLong()
        hash *= 0x100000001b3L
    }
    return hash
}
