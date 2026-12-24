package app.yomi.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * v2 adds the two facts the "continue reading" rail needs: when a chapter was
 * last open, and how many pages it had. Both are additive with a 0 default, so
 * an existing library keeps every chapter exactly where it was.
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE chapter ADD COLUMN lastReadAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE chapter ADD COLUMN totalPages INTEGER NOT NULL DEFAULT 0")
        // Existing rows only knew when the title was last read, not which chapter.
        // Copying that timestamp to chapters that already had progress or were
        // completed keeps the new "continue" query useful after upgrading.
        db.execSQL(
            "UPDATE chapter SET lastReadAt = " +
                "COALESCE((SELECT lastReadAt FROM manga WHERE manga.id = chapter.mangaId), 0) " +
                "WHERE lastPageRead > 0 OR read = 1",
        )
    }
}

/**
 * v3 adds a favorite flag that is independent of library membership and reading
 * progress. The default is off, so every existing title keeps the exact shelf it
 * had before the upgrade; nothing is guessed from chapter counts.
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE manga ADD COLUMN favorite INTEGER NOT NULL DEFAULT 0")
    }
}

/**
 * v4 adds shelf categories and their membership. Both tables are new, so every
 * existing title, chapter and reading progress stays exactly where it was; old
 * titles simply belong to no category until the reader assigns one.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `category` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`name` TEXT NOT NULL, " +
                "`hidden` INTEGER NOT NULL DEFAULT 0)",
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_category_name` ON `category` (`name`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `manga_category` (" +
                "`mangaId` INTEGER NOT NULL, " +
                "`categoryId` INTEGER NOT NULL, " +
                "PRIMARY KEY(`mangaId`, `categoryId`), " +
                "FOREIGN KEY(`mangaId`) REFERENCES `manga`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                "FOREIGN KEY(`categoryId`) REFERENCES `category`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_manga_category_categoryId` " +
                "ON `manga_category` (`categoryId`)",
        )
    }
}
