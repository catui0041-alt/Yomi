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
