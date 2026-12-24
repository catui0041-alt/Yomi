package app.yomi.data

import app.yomi.source.SChapter

/**
 * Which chapter a "continue" action should open.
 *
 * Reading time outranks chapter number. If someone re-read chapter 2 yesterday
 * and stopped at page 4, "continue" must open chapter 2 — not chapter 50 because
 * it happens to be the highest chapter with any progress. Pure so the rule can be
 * tested without a screen and reused by the guide and the title screen.
 */
/**
 * Case-insensitive chapter search. A blank query is not a filter, and numbers
 * are matched as text: a reader looking for "12" should find "Chapter 12" and
 * "الفصل ١٢" only when the name actually contains it, not by volume math.
 */
fun filterChapters(chapters: List<ChapterEntity>, query: String): List<ChapterEntity> {
    val needle = query.trim()
    if (needle.isEmpty()) return chapters
    return chapters.filter { it.name.contains(needle, ignoreCase = true) }
}

/** How the chapter list is shown. Stored chapter order stays the reading order. */
enum class ChapterOrder { OldestFirst, NewestFirst }

fun orderChapters(chapters: List<ChapterEntity>, order: ChapterOrder): List<ChapterEntity> =
    when (order) {
        // sortedBy is stable, so chapters with the same number keep the source order.
        ChapterOrder.OldestFirst -> chapters.sortedBy { it.number }
        ChapterOrder.NewestFirst -> chapters.sortedByDescending { it.number }
    }

/**
 * The chapters a refresh actually brought in: incoming urls the shelf has never
 * stored. A known url can still change its name or date, so it is not news and
 * must not raise an update every time the source is checked.
 */
fun newChapterUrls(
    existing: List<ChapterEntity>,
    incoming: List<SChapter>,
): List<String> {
    val known = existing.mapTo(HashSet(existing.size)) { it.url }
    return incoming.map { it.url }.filterNot { it in known }
}

fun resumeChapter(chapters: List<ChapterEntity>): ChapterEntity? {
    val inProgress = chapters
        .filter { !it.read && it.lastPageRead > 0 }
        .maxByOrNull { it.lastReadAt }
    if (inProgress != null) return inProgress

    chapters.firstOrNull { !it.read }?.let { return it }

    return chapters.maxWithOrNull(
        compareBy<ChapterEntity> { it.lastReadAt }.thenBy { it.number },
    )
}
