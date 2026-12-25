package app.yomi.data

import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Replays the exported Room schemas in an in-memory SQLite database and checks
 * that the migration SQL turns schema 1 into exactly the latest exported schema.
 * This runs on the JVM, so it catches a forgotten migration as soon as a schema
 * file is bumped, without an emulator.
 */
class MigrationSchemaTest {

    private val schemaDir: File by lazy { locateSchemaDir() }

    private fun locateSchemaDir(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        val candidates = listOf(
            File(cwd, "schemas/app.yomi.data.YomiDatabase"),
            File(cwd, "app/schemas/app.yomi.data.YomiDatabase"),
            File(cwd.parentFile ?: cwd, "app/schemas/app.yomi.data.YomiDatabase"),
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Room schema directory not found from ${cwd.absolutePath}: $candidates")
    }

    private fun exportedVersions(): List<Int> = schemaDir.listFiles().orEmpty()
        .mapNotNull { file ->
            Regex("""^(\d+)\.json$""").matchEntire(file.name)?.groupValues?.get(1)?.toInt()
        }
        .sorted()

    private fun latestVersion(): Int = exportedVersions().lastOrNull()
        ?: error("no exported schema JSON in $schemaDir")

    private fun database(version: Int): JsonObject =
        Json.parseToJsonElement(File(schemaDir, "$version.json").readText())
            .jsonObject.getValue("database").jsonObject

    private fun createSchema(conn: Connection, version: Int) {
        val schema = database(version)
        fun exec(sql: String) {
            conn.createStatement().use { it.execute(sql) }
        }

        schema["setupQueries"]?.jsonArray?.forEach { exec(it.jsonPrimitive.content) }

        schema.getValue("entities").jsonArray.forEach { element ->
            val entity = element.jsonObject
            val table = entity.getValue("tableName").jsonPrimitive.content
            exec(entity.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
            entity["indices"]?.jsonArray?.forEach { index ->
                val sql = index.jsonObject["createSql"]?.jsonPrimitive?.content ?: return@forEach
                exec(sql.replace("\${TABLE_NAME}", table))
            }
        }

        schema["views"]?.jsonArray?.forEach { element ->
            val view = element.jsonObject
            val sql = view["createSql"]?.jsonPrimitive?.content ?: return@forEach
            val name = view["viewName"]?.jsonPrimitive?.content ?: ""
            exec(sql.replace("\${TABLE_NAME}", name))
        }
    }

    private fun seedV1(conn: Connection) {
        conn.prepareStatement(
            "INSERT INTO manga (id, sourceId, url, title, inLibrary, lastReadAt, addedAt) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?)",
        ).use { statement ->
            fun add(id: Long, title: String, lastReadAt: Long, addedAt: Long) {
                statement.setLong(1, id)
                statement.setString(2, "local")
                statement.setString(3, "/$title")
                statement.setString(4, title)
                statement.setInt(5, 1)
                statement.setLong(6, lastReadAt)
                statement.setLong(7, addedAt)
                statement.executeUpdate()
            }
            add(id = 1L, title = "Alpha", lastReadAt = 111L, addedAt = 1_001L)
            add(id = 2L, title = "Beta", lastReadAt = 0L, addedAt = 1_002L)
        }

        conn.prepareStatement(
            "INSERT INTO chapter (mangaId, url, name, number, read, lastPageRead, uploadedAt) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?)",
        ).use { statement ->
            fun add(
                mangaId: Long,
                url: String,
                name: String,
                number: Double,
                read: Int,
                lastPageRead: Int,
                uploadedAt: Long,
            ) {
                statement.setLong(1, mangaId)
                statement.setString(2, url)
                statement.setString(3, name)
                statement.setDouble(4, number)
                statement.setInt(5, read)
                statement.setInt(6, lastPageRead)
                statement.setLong(7, uploadedAt)
                statement.executeUpdate()
            }
            // Progress on a manga that was read: inherits 111.
            add(1L, "/alpha/1", "Chapter 1", 1.0, 0, 5, 2_001L)
            // Marked complete with no page counter: also inherits 111.
            add(1L, "/alpha/2", "Chapter 2", 2.0, 1, 0, 2_002L)
            // Unread chapter on a manga never read: stays 0.
            add(2L, "/beta/1", "Chapter 1", 1.0, 0, 0, 2_003L)
        }
    }

    private fun migrate(conn: Connection, targetVersion: Int) {
        for (version in 1 until targetVersion) {
            val statements = YomiMigrationSql.all[version]
                ?: error("no migration SQL for version $version -> ${version + 1}")
            for (sql in statements) {
                conn.createStatement().use { it.execute(sql) }
            }
        }
    }

    private fun execute(conn: Connection, sql: String) {
        conn.createStatement().use { it.execute(sql) }
    }

    private fun queryLong(conn: Connection, sql: String): Long =
        conn.createStatement().use { statement ->
            statement.executeQuery(sql).use { rows ->
                assertTrue("expected one row for: $sql", rows.next())
                rows.getLong(1)
            }
        }

    private fun columnNames(conn: Connection, table: String): Set<String> =
        conn.createStatement().use { statement ->
            statement.executeQuery("PRAGMA table_info(${quote(table)})").use { rows ->
                buildSet {
                    while (rows.next()) add(rows.getString("name"))
                }
            }
        }

    private fun quote(identifier: String): String =
        "\"" + identifier.replace("\"", "\"\"") + "\""

    private fun normalizeDefault(raw: String?): String? {
        if (raw == null) return null
        val trimmed = raw.trim()
        val number = trimmed.toBigDecimalOrNull()
        if (number != null) {
            val stripped = number.stripTrailingZeros()
            return if (stripped.scale() <= 0) {
                stripped.toBigInteger().toString()
            } else {
                stripped.toPlainString()
            }
        }
        return trimmed.lowercase()
    }

    private data class ColumnInfo(
        val cid: Int,
        val name: String,
        val type: String,
        val notNull: Int,
        val default: String?,
        val primaryKey: Int,
    )

    private data class RawIndex(
        val name: String,
        val unique: Int,
        val origin: String,
    )

    private data class RawForeignKey(
        val id: Int,
        val seq: Int,
        val table: String,
        val from: String,
        val to: String,
        val onUpdate: String,
        val onDelete: String,
        val match: String,
    )

    private data class IndexInfo(
        val name: String,
        val unique: Int,
        val origin: String,
        val columns: List<String?>,
    )

    private data class ForeignKeyInfo(
        val table: String,
        val columns: List<String>,
        val referencedColumns: List<String>,
        val onUpdate: String,
        val onDelete: String,
        val match: String,
    )

    private data class TableInfo(
        val columns: List<ColumnInfo>,
        val indexes: List<IndexInfo>,
        val foreignKeys: List<ForeignKeyInfo>,
    )

    private fun snapshot(conn: Connection): Map<String, TableInfo> {
        val tables = conn.createStatement().use { statement ->
            statement.executeQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table' " +
                    "AND name NOT LIKE 'sqlite_%' ORDER BY name",
            ).use { rows ->
                buildList {
                    while (rows.next()) add(rows.getString(1))
                }
            }
        }
        return tables.associateWith { table -> describe(conn, table) }
    }

    private fun describe(conn: Connection, table: String): TableInfo {
        val columns = conn.createStatement().use { statement ->
            statement.executeQuery("PRAGMA table_info(${quote(table)})").use { rows ->
                buildList {
                    while (rows.next()) {
                        add(
                            ColumnInfo(
                                cid = rows.getInt("cid"),
                                name = rows.getString("name"),
                                type = rows.getString("type").uppercase(),
                                notNull = rows.getInt("notnull"),
                                default = normalizeDefault(rows.getString("dflt_value")),
                                primaryKey = rows.getInt("pk"),
                            ),
                        )
                    }
                }.sortedBy { it.cid }
            }
        }

        val rawIndexes = conn.createStatement().use { statement ->
            statement.executeQuery("PRAGMA index_list(${quote(table)})").use { rows ->
                buildList {
                    while (rows.next()) {
                        add(
                            RawIndex(
                                name = rows.getString("name"),
                                unique = rows.getInt("unique"),
                                origin = rows.getString("origin") ?: "",
                            ),
                        )
                    }
                }
            }
        }
        val indexes = rawIndexes.map { raw ->
            val indexColumns = conn.createStatement().use { statement ->
                statement.executeQuery("PRAGMA index_info(${quote(raw.name)})").use { info ->
                    buildList {
                        while (info.next()) add(info.getInt("seqno") to info.getString("name"))
                    }.sortedBy { it.first }.map { it.second }
                }
            }
            IndexInfo(raw.name, raw.unique, raw.origin, indexColumns)
        }.sortedBy { it.name }

        val foreignKeys = conn.createStatement().use { statement ->
            statement.executeQuery("PRAGMA foreign_key_list(${quote(table)})").use { rows ->
                val grouped = linkedMapOf<Int, MutableList<RawForeignKey>>()
                while (rows.next()) {
                    val raw = RawForeignKey(
                        id = rows.getInt("id"),
                        seq = rows.getInt("seq"),
                        table = rows.getString("table"),
                        from = rows.getString("from"),
                        to = rows.getString("to"),
                        onUpdate = rows.getString("on_update"),
                        onDelete = rows.getString("on_delete"),
                        match = rows.getString("match"),
                    )
                    grouped.getOrPut(raw.id) { mutableListOf() }.add(raw)
                }
                grouped.values.map { parts ->
                    val ordered = parts.sortedBy { it.seq }
                    ForeignKeyInfo(
                        table = ordered.first().table,
                        columns = ordered.map { it.from },
                        referencedColumns = ordered.map { it.to },
                        onUpdate = ordered.first().onUpdate,
                        onDelete = ordered.first().onDelete,
                        match = ordered.first().match,
                    )
                }
            }
        }.sortedWith(
            compareBy<ForeignKeyInfo> { it.table }
                .thenBy { it.columns.joinToString(",") }
                .thenBy { it.referencedColumns.joinToString(",") },
        )

        return TableInfo(columns, indexes, foreignKeys)
    }

    @Test
    fun `migration steps cover every exported schema version`() {
        val versions = exportedVersions()
        val latest = latestVersion()
        assertTrue("expected schemas 1..4, found $versions", versions.containsAll((1..latest).toList()))
        assertEquals(
            "YomiMigrationSql.all must have one step for every version before $latest",
            (1 until latest).toSet(),
            YomiMigrationSql.all.keys.toSet(),
        )
    }

    @Test
    fun `v1 migrates to the latest exported schema and keeps its data`() {
        val latest = latestVersion()
        DriverManager.getConnection("jdbc:sqlite::memory:").use { migrated ->
            createSchema(migrated, 1)
            seedV1(migrated)
            migrate(migrated, latest)

            DriverManager.getConnection("jdbc:sqlite::memory:").use { fresh ->
                createSchema(fresh, latest)
                assertEquals(
                    "migrated v1 schema differs from exported v$latest schema",
                    snapshot(fresh),
                    snapshot(migrated),
                )
            }

            assertEquals(2L, queryLong(migrated, "SELECT COUNT(*) FROM manga"))
            assertEquals(3L, queryLong(migrated, "SELECT COUNT(*) FROM chapter"))
            assertEquals(0L, queryLong(migrated, "SELECT COUNT(*) FROM category"))
            assertEquals(0L, queryLong(migrated, "SELECT COUNT(*) FROM manga_category"))

            val titles = migrated.createStatement().use { statement ->
                statement.executeQuery("SELECT id, title FROM manga ORDER BY id").use { rows ->
                    buildMap {
                        while (rows.next()) put(rows.getLong(1), rows.getString(2))
                    }
                }
            }
            assertEquals(mapOf(1L to "Alpha", 2L to "Beta"), titles)

            val lastReadAt = migrated.createStatement().use { statement ->
                statement.executeQuery("SELECT url, lastReadAt FROM chapter ORDER BY url").use { rows ->
                    buildMap {
                        while (rows.next()) put(rows.getString(1), rows.getLong(2))
                    }
                }
            }
            assertEquals(
                mapOf("/alpha/1" to 111L, "/alpha/2" to 111L, "/beta/1" to 0L),
                lastReadAt,
            )

            assertEquals(
                0L,
                queryLong(migrated, "SELECT COUNT(*) FROM chapter WHERE totalPages != 0"),
            )
            assertEquals(
                0L,
                queryLong(migrated, "SELECT COUNT(*) FROM manga WHERE favorite != 0"),
            )
            assertTrue(
                "manga.favorite missing after migration",
                columnNames(migrated, "manga").contains("favorite"),
            )
            assertTrue(
                "chapter.lastReadAt/totalPages missing after migration",
                columnNames(migrated, "chapter").containsAll(listOf("lastReadAt", "totalPages")),
            )
        }
    }

    @Test
    fun `deleting a manga cascades to its chapters and category memberships`() {
        val latest = latestVersion()
        DriverManager.getConnection("jdbc:sqlite::memory:").use { conn ->
            createSchema(conn, 1)
            seedV1(conn)
            migrate(conn, latest)

            execute(conn, "PRAGMA foreign_keys = ON")
            assertEquals(1L, queryLong(conn, "PRAGMA foreign_keys"))
            execute(conn, "INSERT INTO category (id, name) VALUES (1, 'Shelf')")
            execute(conn, "INSERT INTO manga_category (mangaId, categoryId) VALUES (1, 1)")
            execute(conn, "DELETE FROM manga WHERE id = 1")

            assertEquals(
                0L,
                queryLong(conn, "SELECT COUNT(*) FROM chapter WHERE mangaId = 1"),
            )
            assertEquals(
                1L,
                queryLong(conn, "SELECT COUNT(*) FROM chapter WHERE mangaId = 2"),
            )
            assertEquals(0L, queryLong(conn, "SELECT COUNT(*) FROM manga_category"))
            assertEquals(1L, queryLong(conn, "SELECT COUNT(*) FROM category"))
        }
    }
}
