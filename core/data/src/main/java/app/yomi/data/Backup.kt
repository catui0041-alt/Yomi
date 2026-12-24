package app.yomi.data

import app.yomi.source.mangaId
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/** A library row plus the chapters and category names that belong to it. */
data class BackupTitle(
    val manga: MangaEntity,
    val chapters: List<ChapterEntity>,
    val categories: List<String> = emptyList(),
)

/** A category as the backup records it; hidden is a reading preference, kept with it. */
data class BackupCategory(
    val name: String,
    val hidden: Boolean = false,
)

data class BackupSnapshot(
    val createdAt: Long,
    val titles: List<BackupTitle>,
    val categories: List<BackupCategory> = emptyList(),
)

/** What one restore changed. Reported to the user verbatim. */
data class RestoreReport(
    val restored: Int,
    val added: Int,
    val updated: Int,
    val chapters: Int,
    val categories: Int = 0,
)

/** What a restore would do if confirmed, computed without touching the library. */
data class BackupPreview(
    val newTitles: Int,
    val updatedTitles: Int,
    val chapters: Int,
    val newCategories: Int,
)

class BackupException(message: String) : Exception(message)

/**
 * Reads and writes the only portable form of a Yomi library.
 *
 * The format is explicit JSON rather than a copied SQLite file: a database file
 * is tied to a schema version and a Room identity hash, while a versioned document
 * can be validated before it touches the user's library. Fields are written by
 * hand (no reflection) so a rename in the database cannot silently change the
 * backup contract.
 *
 * Restoring is a merge, never a wipe: a stale backup must not delete a title the
 * user added after making it, nor roll reading progress backwards.
 */
object BackupCodec {

    /**
     * Format 2 adds categories and per-title category names. A format-1 file
     * from an older Yomi is still read; the older reader's fields all survive.
     */
    const val FORMAT = 2
    const val MIN_FORMAT = 1
    const val MAX_BYTES = 32 * 1024 * 1024
    const val MAX_TITLES = 20_000
    const val MAX_CHAPTERS = 200_000
    const val MAX_CATEGORIES = 500

    private const val MAX_SOURCE_ID = 200
    private const val MAX_URL = 4_096
    private const val MAX_TITLE = 1_024
    private const val MAX_NAME = 1_024
    private const val MAX_DESCRIPTION = 40_000
    private const val MAX_CHAPTERS_PER_TITLE = 20_000
    private const val MAX_CATEGORY_NAME = 200
    private const val MAX_CATEGORIES_PER_TITLE = 50

    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    private val JSON = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
    }

    fun encode(snapshot: BackupSnapshot): String {
        val chapterCount = snapshot.titles.sumOf { it.chapters.size }
        if (snapshot.titles.size > MAX_TITLES) {
            throw BackupException("The library has more than $MAX_TITLES titles; the backup format is bounded on purpose.")
        }
        if (chapterCount > MAX_CHAPTERS) {
            throw BackupException("The library has more than $MAX_CHAPTERS chapters; the backup format is bounded on purpose.")
        }

        val categoryEntries = LinkedHashMap<String, BackupCategory>()
        snapshot.categories.forEach { category ->
            categoryEntries.putIfAbsent(category.name.lowercase(), category)
        }
        snapshot.titles.forEach { title ->
            title.categories.forEach { name ->
                categoryEntries.putIfAbsent(name.lowercase(), BackupCategory(name))
            }
        }
        if (categoryEntries.size > MAX_CATEGORIES) {
            throw BackupException("The library has more than $MAX_CATEGORIES categories; the backup format is bounded on purpose.")
        }

        val root = buildJsonObject {
            put("app", JsonPrimitive("Yomi"))
            put("format", JsonPrimitive(FORMAT))
            put("createdAt", JsonPrimitive(snapshot.createdAt))
            put("categories", buildJsonArray {
                categoryEntries.values.forEach { category ->
                    add(
                        buildJsonObject {
                            put("name", JsonPrimitive(category.name))
                            put("hidden", JsonPrimitive(category.hidden))
                        },
                    )
                }
            })
            put("titles", buildJsonArray {
                snapshot.titles.forEach { title ->
                    add(
                        buildJsonObject {
                            put("sourceId", JsonPrimitive(title.manga.sourceId))
                            put("url", JsonPrimitive(title.manga.url))
                            put("title", JsonPrimitive(title.manga.title))
                            put("coverUrl", title.manga.coverUrl.toJson())
                            put("author", title.manga.author.toJson())
                            put("description", title.manga.description.toJson())
                            put("inLibrary", JsonPrimitive(title.manga.inLibrary))
                            put("favorite", JsonPrimitive(title.manga.favorite))
                            put("lastReadAt", JsonPrimitive(title.manga.lastReadAt))
                            put("addedAt", JsonPrimitive(title.manga.addedAt))
                            put("categories", buildJsonArray {
                                title.categories.forEach { name -> add(JsonPrimitive(name)) }
                            })
                            put("chapters", buildJsonArray {
                                title.chapters.forEach { chapter ->
                                    add(
                                        buildJsonObject {
                                            put("url", JsonPrimitive(chapter.url))
                                            put("name", JsonPrimitive(chapter.name))
                                            put("number", JsonPrimitive(chapter.number))
                                            put("read", JsonPrimitive(chapter.read))
                                            put("lastPageRead", JsonPrimitive(chapter.lastPageRead))
                                            put("uploadedAt", JsonPrimitive(chapter.uploadedAt))
                                            put("lastReadAt", JsonPrimitive(chapter.lastReadAt))
                                            put("totalPages", JsonPrimitive(chapter.totalPages))
                                        },
                                    )
                                }
                            })
                        },
                    )
                }
            })
        }
        return JSON.encodeToString(JsonElement.serializer(), root).also { text ->
            if (text.toByteArray(Charsets.UTF_8).size > MAX_BYTES) {
                throw BackupException(
                    "The backup would be larger than ${MAX_BYTES / (1024 * 1024)} MB; " +
                        "this version cannot export it.",
                )
            }
        }
    }

    fun decode(text: String): BackupSnapshot {
        val body = text.removePrefix("\uFEFF")
        if (body.length > MAX_BYTES) {
            throw BackupException("The backup is larger than ${MAX_BYTES / (1024 * 1024)} MB.")
        }
        val root = runCatching { JSON.parseToJsonElement(body) }
            .getOrElse { throw BackupException("This file is not valid JSON.") }
        val obj = root as? JsonObject
            ?: throw BackupException("This file is not a Yomi backup.")

        val format = obj["format"]?.asIntOrNull()
            ?: throw BackupException("This file is not a Yomi backup: the format field is missing.")
        if (format > FORMAT) {
            throw BackupException("This backup was made by a newer version of Yomi (format $format). Update the app first.")
        }
        if (format < MIN_FORMAT || format > FORMAT) {
            throw BackupException(
                "Unsupported backup format $format; this version reads formats $MIN_FORMAT to $FORMAT.",
            )
        }

        val array = obj["titles"] as? JsonArray
            ?: throw BackupException("This backup has no titles list.")
        if (array.size > MAX_TITLES) {
            throw BackupException("This backup has more than $MAX_TITLES titles; it will not be loaded.")
        }

        var chapters = 0
        val parsed = array.map { element ->
            parseTitle(element).also { chapters += it.chapters.size }
        }
        if (chapters > MAX_CHAPTERS) {
            throw BackupException("This backup has more than $MAX_CHAPTERS chapters; it will not be loaded.")
        }
        val titles = dedupe(parsed).map(::withLegacyTimes)
        val declared = parseCategories(obj["categories"])
        val referenced = titles.flatMap { it.categories }
            .distinctBy { it.lowercase() }
            .map { name ->
                declared.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: BackupCategory(name)
            }
        val categories = (declared + referenced).distinctBy { it.name.lowercase() }
        if (categories.size > MAX_CATEGORIES) {
            throw BackupException("This backup has more than $MAX_CATEGORIES categories; it will not be loaded.")
        }

        return BackupSnapshot(
            createdAt = obj["createdAt"]?.asLongOrNull()?.coerceAtLeast(0) ?: 0L,
            titles = titles,
            categories = categories,
        )
    }

    /**
     * Merges [incoming] into [current] without losing a local fact.
     *
     * - membership is a union: restoring an old backup never removes a title;
     * - `lastReadAt` keeps the later value; `addedAt` keeps the earlier one;
     * - per chapter, `read` is a union and `lastPageRead` the maximum;
     * - a chapter from a pre-v2 backup had progress but no timestamp; it inherits
     *   the title's timestamp so "continue reading" does not go blank on restore;
     * - chapters that exist only locally stay (a backup is not a delete list).
     */
    fun merge(current: List<BackupTitle>, incoming: List<BackupTitle>): List<BackupTitle> {
        val byId = LinkedHashMap<Long, BackupTitle>()
        current.forEach { byId[it.manga.id] = it }
        incoming.forEach { next ->
            val existing = byId[next.manga.id]
            byId[next.manga.id] = if (existing == null) next else mergeTitle(existing, next)
        }
        return byId.values.toList().map(::withLegacyTimes)
    }

    /** Merges the whole snapshot: titles as [merge], categories by name and hidden OR. */
    fun mergeSnapshots(current: BackupSnapshot, incoming: BackupSnapshot): BackupSnapshot {
        val categories = LinkedHashMap<String, BackupCategory>()
        val all = current.categories + incoming.categories +
            current.titles.flatMap { title -> title.categories.map { BackupCategory(it) } } +
            incoming.titles.flatMap { title -> title.categories.map { BackupCategory(it) } }
        all.forEach { category ->
            val key = category.name.lowercase()
            val existing = categories[key]
            categories[key] = if (existing == null) {
                category
            } else {
                existing.copy(hidden = existing.hidden || category.hidden)
            }
        }
        return BackupSnapshot(
            createdAt = maxOf(current.createdAt, incoming.createdAt),
            categories = categories.values.toList(),
            titles = merge(current.titles, incoming.titles),
        )
    }

    /** Counts what restoring [incoming] over [current] would add or update, without writing. */
    fun preview(current: BackupSnapshot, incoming: BackupSnapshot): BackupPreview {
        val currentIds = current.titles.mapTo(HashSet(current.titles.size)) { it.manga.id }
        val newTitles = incoming.titles.count { it.manga.id !in currentIds }
        val known = HashSet<String>()
        current.categories.forEach { known += it.name.lowercase() }
        current.titles.forEach { title -> title.categories.forEach { known += it.lowercase() } }
        val incomingCategories = (incoming.categories.map { it.name } +
            incoming.titles.flatMap { it.categories }).distinctBy { it.lowercase() }
        return BackupPreview(
            newTitles = newTitles,
            updatedTitles = incoming.titles.size - newTitles,
            chapters = incoming.titles.sumOf { it.chapters.size },
            newCategories = incomingCategories.count { it.lowercase() !in known },
        )
    }

    private fun mergeTitle(current: BackupTitle, incoming: BackupTitle): BackupTitle {
        val local = current.manga
        val fresh = incoming.manga
        val manga = local.copy(
            title = local.title.ifBlank { fresh.title },
            coverUrl = local.coverUrl ?: fresh.coverUrl,
            author = local.author ?: fresh.author,
            description = local.description ?: fresh.description,
            inLibrary = local.inLibrary || fresh.inLibrary,
            // A favorite is a deliberate act; neither side can unset the other.
            favorite = local.favorite || fresh.favorite,
            lastReadAt = maxOf(local.lastReadAt, fresh.lastReadAt),
            addedAt = earliest(local.addedAt, fresh.addedAt),
        )

        val chapters = LinkedHashMap<String, ChapterEntity>()
        current.chapters.forEach { chapters[it.url] = it }
        incoming.chapters.forEach { next ->
            val existing = chapters[next.url]
            chapters[next.url] = if (existing == null) {
                next
            } else {
                existing.copy(
                    name = existing.name.ifBlank { next.name },
                    number = if (existing.number.isFinite()) existing.number else next.number,
                    read = existing.read || next.read,
                    lastPageRead = maxOf(existing.lastPageRead, next.lastPageRead),
                    uploadedAt = maxOf(existing.uploadedAt, next.uploadedAt),
                    lastReadAt = maxOf(existing.lastReadAt, next.lastReadAt),
                    totalPages = maxOf(existing.totalPages, next.totalPages),
                )
            }
        }
        val categories = (current.categories + incoming.categories)
            .distinctBy { it.lowercase() }
        return BackupTitle(manga, chapters.values.toList(), categories)
    }

    private fun earliest(a: Long, b: Long): Long = when {
        a <= 0 -> b
        b <= 0 -> a
        else -> minOf(a, b)
    }

    /**
     * A format-1 backup written before v0.6 has chapter progress and a title
     * timestamp, but no per-chapter timestamp. Restoring it must still populate
     * the continue rail; the title timestamp is the only honest approximation.
     */
    private fun withLegacyTimes(title: BackupTitle): BackupTitle {
        val stamp = title.manga.lastReadAt
        if (stamp <= 0) return title
        val needsBackfill = title.chapters.any {
            it.lastReadAt <= 0 && (it.read || it.lastPageRead > 0)
        }
        if (!needsBackfill) return title
        return title.copy(
            chapters = title.chapters.map { chapter ->
                if (chapter.lastReadAt <= 0 && (chapter.read || chapter.lastPageRead > 0)) {
                    chapter.copy(lastReadAt = stamp)
                } else {
                    chapter
                }
            },
        )
    }

    private fun dedupe(titles: List<BackupTitle>): List<BackupTitle> =
        merge(emptyList(), titles)

    private fun parseTitle(element: JsonElement): BackupTitle {
        val obj = element as? JsonObject
            ?: throw BackupException("A title entry is not an object.")
        val sourceId = obj.requiredString("sourceId", MAX_SOURCE_ID)
        val url = obj.requiredString("url", MAX_URL)
        val title = obj.requiredString("title", MAX_TITLE)
        val manga = MangaEntity(
            id = mangaId(sourceId, url),
            sourceId = sourceId,
            url = url,
            title = title,
            coverUrl = obj.optionalString("coverUrl", MAX_URL),
            author = obj.optionalString("author", MAX_NAME),
            description = obj.optionalString("description", MAX_DESCRIPTION),
            inLibrary = obj.optionalBoolean("inLibrary"),
            favorite = obj.optionalBoolean("favorite"),
            lastReadAt = obj.optionalLong("lastReadAt").coerceAtLeast(0),
            addedAt = obj.optionalLong("addedAt").coerceAtLeast(0),
        )
        val array = obj["chapters"] as? JsonArray
            ?: throw BackupException("A title entry has no chapters list.")
        if (array.size > MAX_CHAPTERS_PER_TITLE) {
            throw BackupException("A title has more than $MAX_CHAPTERS_PER_TITLE chapters; it will not be loaded.")
        }
        val chapters = array.map { parseChapter(manga.id, it) }
        return BackupTitle(manga, dedupeChapters(chapters), parseTitleCategories(obj["categories"]))
    }

    private fun parseCategories(element: JsonElement?): List<BackupCategory> {
        if (element == null || element is JsonNull) return emptyList()
        val array = element as? JsonArray
            ?: throw BackupException("The categories field must be a list.")
        if (array.size > MAX_CATEGORIES) {
            throw BackupException("This backup has more than $MAX_CATEGORIES categories; it will not be loaded.")
        }
        val byName = LinkedHashMap<String, BackupCategory>()
        array.forEach { item ->
            val obj = item as? JsonObject
                ?: throw BackupException("A category entry is not an object.")
            val name = obj.requiredString("name", MAX_CATEGORY_NAME)
            val category = BackupCategory(name = name, hidden = obj.optionalBoolean("hidden"))
            val key = name.lowercase()
            val existing = byName[key]
            byName[key] = if (existing == null) {
                category
            } else {
                existing.copy(hidden = existing.hidden || category.hidden)
            }
        }
        return byName.values.toList()
    }

    private fun parseTitleCategories(element: JsonElement?): List<String> {
        if (element == null || element is JsonNull) return emptyList()
        val array = element as? JsonArray
            ?: throw BackupException("The categories field of a title must be a list.")
        if (array.size > MAX_CATEGORIES_PER_TITLE) {
            throw BackupException("A title has more than $MAX_CATEGORIES_PER_TITLE categories; it will not be loaded.")
        }
        val names = LinkedHashMap<String, String>()
        array.forEach { item ->
            val primitive = item as? JsonPrimitive
                ?: throw BackupException("A title category must be text.")
            if (!primitive.isString) {
                throw BackupException("A title category must be text.")
            }
            val name = primitive.content.trim()
            if (name.isEmpty()) {
                throw BackupException("A title category is empty.")
            }
            if (name.length > MAX_CATEGORY_NAME) {
                throw BackupException("A title category is longer than $MAX_CATEGORY_NAME characters.")
            }
            names.putIfAbsent(name.lowercase(), name)
        }
        return names.values.toList()
    }

    private fun parseChapter(mangaId: Long, element: JsonElement): ChapterEntity {
        val obj = element as? JsonObject
            ?: throw BackupException("A chapter entry is not an object.")
        val number = obj.optionalFloat("number")
        if (!number.isFinite()) {
            throw BackupException("A chapter has an invalid number.")
        }
        return ChapterEntity(
            mangaId = mangaId,
            url = obj.requiredString("url", MAX_URL),
            name = obj.requiredString("name", MAX_NAME),
            number = number,
            read = obj.optionalBoolean("read"),
            lastPageRead = obj.optionalLong("lastPageRead").coerceAtLeast(0).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            uploadedAt = obj.optionalLong("uploadedAt").coerceAtLeast(0),
            lastReadAt = obj.optionalLong("lastReadAt").coerceAtLeast(0),
            totalPages = obj.optionalLong("totalPages").coerceAtLeast(0).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        )
    }

    private fun dedupeChapters(chapters: List<ChapterEntity>): List<ChapterEntity> {
        val byUrl = LinkedHashMap<String, ChapterEntity>()
        chapters.forEach { next ->
            val existing = byUrl[next.url]
            byUrl[next.url] = if (existing == null) {
                next
            } else {
                existing.copy(
                    read = existing.read || next.read,
                    lastPageRead = maxOf(existing.lastPageRead, next.lastPageRead),
                    uploadedAt = maxOf(existing.uploadedAt, next.uploadedAt),
                    lastReadAt = maxOf(existing.lastReadAt, next.lastReadAt),
                    totalPages = maxOf(existing.totalPages, next.totalPages),
                )
            }
        }
        return byUrl.values.toList()
    }

    private fun JsonObject.requiredString(key: String, maxLength: Int): String {
        val primitive = this[key] as? JsonPrimitive
            ?: throw BackupException("A required text field is missing: $key.")
        if (!primitive.isString) {
            throw BackupException("The field $key must be text.")
        }
        val value = primitive.content
        if (value.isBlank()) {
            throw BackupException("The field $key is empty.")
        }
        if (value.length > maxLength) {
            throw BackupException("The field $key is longer than $maxLength characters.")
        }
        return value
    }

    private fun JsonObject.optionalString(key: String, maxLength: Int): String? {
        val element = this[key] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive
            ?: throw BackupException("The field $key must be text.")
        if (!primitive.isString) {
            throw BackupException("The field $key must be text.")
        }
        if (primitive.content.length > maxLength) {
            throw BackupException("The field $key is longer than $maxLength characters.")
        }
        return primitive.content.ifBlank { null }
    }

    private fun JsonObject.optionalLong(key: String): Long {
        val element = this[key] ?: return 0L
        if (element is JsonNull) return 0L
        return element.asLongOrNull() ?: 0L
    }

    private fun JsonObject.optionalBoolean(key: String): Boolean {
        val element = this[key] ?: return false
        if (element is JsonNull) return false
        val primitive = element as? JsonPrimitive
            ?: throw BackupException("The field $key must be true or false.")
        return primitive.booleanOrNull
            ?: throw BackupException("The field $key must be true or false.")
    }

    private fun JsonObject.optionalFloat(key: String): Float {
        val element = this[key] ?: return 0f
        if (element is JsonNull) return 0f
        val primitive = element as? JsonPrimitive
            ?: throw BackupException("The field $key must be a number.")
        return primitive.floatOrNull
            ?: throw BackupException("The field $key must be a number.")
    }

    private fun JsonElement.asIntOrNull(): Int? = (this as? JsonPrimitive)?.intOrNull
    private fun JsonElement.asLongOrNull(): Long? = (this as? JsonPrimitive)?.longOrNull

    private fun String?.toJson(): JsonElement = this?.let(::JsonPrimitive) ?: JsonNull
}

/**
 * Reads a document through SAF with a hard byte ceiling.
 *
 * The ceiling is enforced while reading, not after: a provider can hand back a
 * stream of unknown length, and "read it all then check" is how a picker turns
 * into an out-of-memory crash.
 */
object BackupIO {

    fun readLimited(input: InputStream, maxBytes: Int): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) {
                throw BackupException("The backup is larger than ${maxBytes / (1024 * 1024)} MB.")
            }
            output.write(buffer, 0, read)
        }
        return String(output.toByteArray(), Charsets.UTF_8)
    }
}

/** SAF I/O for backups. Kept apart from [BackupCodec] so the format stays testable. */
class BackupStore(private val resolver: android.content.ContentResolver) {

    fun write(uri: android.net.Uri, text: String) {
        // "wt" truncates, which is what an export needs. A provider that refuses
        // the mode gets a plain "w" fallback rather than a failed backup.
        val stream = resolver.openOutputStream(uri, "wt") ?: resolver.openOutputStream(uri)
            ?: throw BackupException("The backup file could not be opened for writing.")
        stream.bufferedWriter(Charsets.UTF_8).use { it.write(text) }
    }

    fun read(uri: android.net.Uri): String {
        val stream = resolver.openInputStream(uri)
            ?: throw BackupException("The backup file could not be opened.")
        return stream.use { BackupIO.readLimited(it, BackupCodec.MAX_BYTES) }
    }
}
