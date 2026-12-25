package app.yomi.data

import app.yomi.source.mangaId
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {

    @Test
    fun `round trip keeps titles, unicode, nullable fields and progress`() {
        val id = mangaId("local", "Solo Leveling")
        val snapshot = BackupSnapshot(
            createdAt = 1_700_000_000_000,
            titles = listOf(
                BackupTitle(
                    manga = MangaEntity(
                        id = id,
                        sourceId = "local",
                        url = "Solo Leveling",
                        title = "سولو ليفلينغ\nSolo Leveling",
                        coverUrl = "file:///cover.jpg",
                        author = null,
                        description = "وصف",
                        inLibrary = true,
                        lastReadAt = 42,
                        addedAt = 7,
                        favorite = true,
                    ),
                    chapters = listOf(
                        ChapterEntity(
                            mangaId = id,
                            url = "Solo Leveling/001",
                            name = "الفصل ١",
                            number = 1.5f,
                            read = true,
                            lastPageRead = 39,
                            uploadedAt = 100,
                            lastReadAt = 123,
                            totalPages = 40,
                        ),
                    ),
                ),
            ),
        )

        val decoded = BackupCodec.decode(BackupCodec.encode(snapshot))

        assertEquals(snapshot, decoded)
        assertFalse(BackupCodec.encode(snapshot).contains("\"id\""))
    }

    @Test
    fun `restore into an empty database rebuilds the library`() = runBlocking {
        val dao = FakeDao()
        val repo = LibraryRepository(dao)
        val snapshot = snapshotOf(title = "Alpha", page = 3)

        val report = repo.restore(snapshot)

        assertEquals(1, report.restored)
        assertEquals(1, report.added)
        assertEquals(0, report.updated)
        assertEquals(1, report.chapters)
        assertEquals(1, dao.mangaRows.size)
        assertEquals(3, dao.chapterRows.values.single().lastPageRead)
        assertEquals(1, repo.snapshot().titles.size)
    }

    @Test
    fun `merge keeps local facts and fills what the backup knows`() {
        val id = mangaId("local", "Alpha")
        val local = BackupTitle(
            manga = MangaEntity(
                id = id,
                sourceId = "local",
                url = "Alpha",
                title = "Alpha",
                coverUrl = null,
                author = null,
                description = null,
                inLibrary = false,
                lastReadAt = 200,
                addedAt = 50,
                favorite = false,
            ),
            chapters = listOf(
                chapter(id, "Alpha/1", page = 20, read = false),
                chapter(id, "Alpha/local-only", page = 3, read = false),
            ),
        )
        val incoming = BackupTitle(
            manga = MangaEntity(
                id = id,
                sourceId = "local",
                url = "Alpha",
                title = "Alpha (renamed)",
                coverUrl = "file:///new.jpg",
                author = "Author",
                description = null,
                inLibrary = true,
                lastReadAt = 100,
                addedAt = 80,
                favorite = true,
            ),
            chapters = listOf(
                chapter(id, "Alpha/1", page = 5, read = true),
                chapter(id, "Alpha/2", page = 1, read = false),
            ),
        )

        val merged = BackupCodec.merge(listOf(local), listOf(incoming)).single()

        assertEquals("Alpha", merged.manga.title)
        assertEquals("file:///new.jpg", merged.manga.coverUrl)
        assertEquals("Author", merged.manga.author)
        assertTrue(merged.manga.inLibrary)
        assertTrue(merged.manga.favorite)
        assertEquals(200L, merged.manga.lastReadAt)
        assertEquals(50L, merged.manga.addedAt)
        assertEquals(3, merged.chapters.size)
        val first = merged.chapters.first { it.url == "Alpha/1" }
        assertEquals(20, first.lastPageRead)
        assertTrue(first.read)
        assertNotNull(merged.chapters.firstOrNull { it.url == "Alpha/local-only" })
        assertNotNull(merged.chapters.firstOrNull { it.url == "Alpha/2" })
    }

    @Test
    fun `a stale backup never removes a local title`() = runBlocking {
        val dao = FakeDao()
        val repo = LibraryRepository(dao)
        repo.restore(snapshotOf(title = "Alpha", page = 2, sourceId = "local"))
        repo.restore(snapshotOf(title = "Beta", page = 0, sourceId = "local"))

        assertEquals(2, dao.mangaRows.size)
        assertTrue(dao.mangaRows.values.any { it.title == "Alpha" })
        assertTrue(dao.mangaRows.values.any { it.title == "Beta" })
    }

    @Test
    fun `a legacy backup without chapter timestamps still feeds continue reading`() {
        val decoded = BackupCodec.decode(
            """{"app":"Yomi","format":1,"titles":[{"sourceId":"local","url":"Alpha",""" +
                """"title":"Alpha","lastReadAt":500,"inLibrary":true,"chapters":[""" +
                """{"url":"Alpha/1","name":"1","number":1,"lastPageRead":3}]}]}""",
        )

        assertEquals(500L, decoded.titles.single().chapters.single().lastReadAt)
    }

    @Test
    fun `a backup without a favorite field restores it as off`() {
        val decoded = BackupCodec.decode(
            """{"app":"Yomi","format":1,"titles":[{"sourceId":"local","url":"Alpha",""" +
                """"title":"Alpha","inLibrary":true,"chapters":[]}]}""",
        )

        assertFalse(decoded.titles.single().manga.favorite)
    }

    @Test
    fun `a newer format is refused with an explicit message`() {
        val error = assertThrows(BackupException::class.java) {
            BackupCodec.decode("""{"app":"Yomi","format":3,"titles":[]}""")
        }
        assertTrue(error.message.orEmpty().contains("newer version"))
    }

    @Test
    fun `format two keeps categories, hidden flag and assignments through a round trip`() {
        val id = mangaId("local", "Alpha")
        val snapshot = BackupSnapshot(
            createdAt = 99,
            categories = listOf(BackupCategory("Reading", hidden = true), BackupCategory("Empty")),
            titles = listOf(
                BackupTitle(
                    manga = MangaEntity(
                        id = id, sourceId = "local", url = "Alpha", title = "Alpha",
                        coverUrl = null, author = null, description = null, inLibrary = true,
                    ),
                    chapters = listOf(chapter(id, "Alpha/1", page = 2, read = false)),
                    categories = listOf("Reading", "Favorites"),
                ),
            ),
        )

        val json = BackupCodec.encode(snapshot)
        val decoded = BackupCodec.decode(json)

        assertTrue(json.contains("\"format\": 2"))
        assertEquals("Reading", decoded.categories.first { it.name == "Reading" }.name)
        assertTrue(decoded.categories.first { it.name == "Reading" }.hidden)
        assertTrue(decoded.categories.any { it.name == "Empty" })
        assertTrue(decoded.categories.any { it.name == "Favorites" })
        assertEquals(listOf("Reading", "Favorites"), decoded.titles.single().categories)
    }

    @Test
    fun `a format one file without categories still reads`() {
        val decoded = BackupCodec.decode(
            """{"app":"Yomi","format":1,"titles":[{"sourceId":"local","url":"Alpha",""" +
                """"title":"Alpha","inLibrary":true,"chapters":[]}]}""",
        )
        assertTrue(decoded.categories.isEmpty())
        assertTrue(decoded.titles.single().categories.isEmpty())
        assertEquals("Alpha", decoded.titles.single().manga.title)
    }

    @Test
    fun `preview counts new and updated titles, chapters and categories without writing`() {
        val dao = FakeDao()
        val repo = LibraryRepository(dao)
        val current = BackupSnapshot(createdAt = 1, titles = listOf(titleOf("Alpha", "Reading")))
        runBlocking {
            repo.restore(current)
            val backup = BackupSnapshot(
                createdAt = 2,
                categories = listOf(BackupCategory("Reading"), BackupCategory("Later")),
                titles = listOf(
                    titleOf("Alpha", "Reading"),
                    titleOf("Beta", "Later"),
                ),
            )
            val preview = repo.previewRestore(backup)
            assertEquals(1, preview.newTitles)
            assertEquals(1, preview.updatedTitles)
            assertEquals(2, preview.chapters)
            assertEquals(1, preview.newCategories)
            assertEquals(1, dao.mangaRows.size)
        }
    }

    @Test
    fun `restoring format two merges categories by name and never removes local assignments`() = runBlocking {
        val dao = FakeDao()
        val repo = LibraryRepository(dao)
        repo.restore(BackupSnapshot(createdAt = 1, titles = listOf(titleOf("Alpha", "Reading"))))

        val report = repo.restore(
            BackupSnapshot(
                createdAt = 2,
                categories = listOf(BackupCategory("Reading", hidden = true), BackupCategory("Later")),
                titles = listOf(titleOf("Alpha", "Later")),
            ),
        )

        assertEquals(1, report.categories)
        val alpha = dao.mangaRows.values.single()
        val names = dao.categoryRows.values.associate { it.id to it.name }
        val assigned = dao.assignmentRows.filter { it.mangaId == alpha.id }
            .mapNotNull { names[it.categoryId] }.toSet()
        assertEquals(setOf("Reading", "Later"), assigned)
        assertTrue(dao.categoryRows.values.first { it.name == "Reading" }.hidden)
    }

    @Test
    fun `restoring over a local library never lowers progress and keeps hidden flags`() = runBlocking {
        val dao = FakeDao()
        val repo = LibraryRepository(dao)
        val id = mangaId("local", "Alpha")
        repo.restore(
            BackupSnapshot(
                createdAt = 1,
                categories = listOf(BackupCategory("Reading")),
                titles = listOf(
                    BackupTitle(
                        manga = MangaEntity(
                            id = id, sourceId = "local", url = "Alpha", title = "Alpha",
                            coverUrl = null, author = null, description = null, inLibrary = true,
                            lastReadAt = 200, addedAt = 50, favorite = true,
                        ),
                        chapters = listOf(
                            chapter(id, "Alpha/1", page = 20, read = false)
                                .copy(totalPages = 40, lastReadAt = 210),
                        ),
                        categories = listOf("Reading"),
                    ),
                ),
            ),
        )

        val report = repo.restore(
            BackupSnapshot(
                createdAt = 2,
                categories = listOf(BackupCategory("Reading", hidden = true)),
                titles = listOf(
                    BackupTitle(
                        manga = MangaEntity(
                            id = id, sourceId = "local", url = "Alpha", title = "Alpha",
                            coverUrl = null, author = null, description = null, inLibrary = true,
                            lastReadAt = 100, addedAt = 80, favorite = false,
                        ),
                        chapters = listOf(chapter(id, "Alpha/1", page = 5, read = true)),
                        categories = listOf("Reading"),
                    ),
                ),
            ),
        )

        assertEquals(1, report.restored)
        assertEquals(1, report.updated)
        assertEquals(0, report.added)
        val manga = dao.mangaRows.values.single()
        assertEquals(200L, manga.lastReadAt)
        assertEquals(50L, manga.addedAt)
        assertTrue(manga.favorite)
        val stored = dao.chapterRows.values.single()
        assertEquals(20, stored.lastPageRead)
        assertTrue(stored.read)
        assertEquals(40, stored.totalPages)
        assertEquals(210L, stored.lastReadAt)
        val category = dao.categoryRows.values.single()
        assertTrue(category.hidden)
        assertEquals(1, dao.assignmentRows.count { it.mangaId == manga.id && it.categoryId == category.id })
    }

    private fun titleOf(title: String, category: String): BackupTitle {
        val id = mangaId("local", title)
        return BackupTitle(
            manga = MangaEntity(
                id = id, sourceId = "local", url = title, title = title,
                coverUrl = null, author = null, description = null, inLibrary = true,
            ),
            chapters = listOf(chapter(id, "$title/1", page = 1, read = false)),
            categories = listOf(category),
        )
    }

    @Test
    fun `malformed json is refused, not thrown as a raw parser error`() {
        val error = assertThrows(BackupException::class.java) {
            BackupCodec.decode("{not json")
        }
        assertTrue(error.message.orEmpty().contains("valid JSON"))
    }

    @Test
    fun `a title without a source is refused`() {
        val error = assertThrows(BackupException::class.java) {
            BackupCodec.decode(
                """{"app":"Yomi","format":1,"titles":[{"url":"x","title":"X","chapters":[]}]}""",
            )
        }
        assertTrue(error.message.orEmpty().contains("sourceId"))
    }

    @Test
    fun `reading a document stops at the byte ceiling`() {
        val bytes = ByteArray(64) { 'a'.code.toByte() }
        val error = assertThrows(BackupException::class.java) {
            BackupIO.readLimited(ByteArrayInputStream(bytes), maxBytes = 32)
        }
        assertTrue(error.message.orEmpty().contains("larger than"))
    }

    @Test
    fun `reading a document keeps utf-8 text intact`() {
        val text = "يامي"
        val read = BackupIO.readLimited(
            ByteArrayInputStream(text.toByteArray(StandardCharsets.UTF_8)),
            maxBytes = 1_024,
        )
        assertEquals(text, read)
    }

    private fun snapshotOf(title: String, page: Int, sourceId: String = "local"): BackupSnapshot {
        val id = mangaId(sourceId, title)
        return BackupSnapshot(
            createdAt = 1,
            titles = listOf(
                BackupTitle(
                    manga = MangaEntity(
                        id = id,
                        sourceId = sourceId,
                        url = title,
                        title = title,
                        coverUrl = null,
                        author = null,
                        description = null,
                        inLibrary = true,
                    ),
                    chapters = listOf(chapter(id, "$title/1", page = page, read = false)),
                ),
            ),
        )
    }

    private fun chapter(id: Long, url: String, page: Int, read: Boolean): ChapterEntity =
        ChapterEntity(
            mangaId = id,
            url = url,
            name = url.substringAfterLast('/'),
            number = 1f,
            read = read,
            lastPageRead = page,
        )
}
