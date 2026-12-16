package com.kmab.deft.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object DatabaseMigrations {
    @Suppress("MagicNumber")
    val FROM_16_TO_17 =
        object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                AuthorIdentityMigration.create(db)
                createMetadataTables(db)
            }
        }

    @Suppress("MagicNumber")
    val FROM_15_TO_16 =
        object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN hideExtractedAuthors INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE import_undo (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, batch TEXT NOT NULL, " +
                        "hash TEXT NOT NULL, field TEXT NOT NULL, label TEXT NOT NULL, " +
                        "previous TEXT NOT NULL, applied TEXT NOT NULL, " +
                        "FOREIGN KEY(hash) REFERENCES books(contentHash) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL("CREATE INDEX index_import_undo_hash ON import_undo (hash)")
            }
        }

    @Suppress("MagicNumber")
    val FROM_14_TO_15 =
        object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE read_throughs ADD COLUMN rating REAL")
                db.execSQL("ALTER TABLE books ADD COLUMN ratingOverride REAL")
                db.execSQL("UPDATE books SET ratingOverride = rating WHERE rating IS NOT NULL")
            }
        }

    @Suppress("MagicNumber")
    val FROM_13_TO_14 =
        object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN converterMetadataVersion INTEGER")
            }
        }

    @Suppress("MagicNumber")
    val FROM_12_TO_13 =
        object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN readerPrefsJson TEXT")
            }
        }

    @Suppress("MagicNumber")
    val FROM_11_TO_12 =
        object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val reference = "FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE"
                db.execSQL(
                    "CREATE TABLE edition_matches (bookId INTEGER PRIMARY KEY NOT NULL, editionId TEXT NOT NULL, " +
                        "workId TEXT NOT NULL, canonicalTitle TEXT NOT NULL, canonicalAuthors TEXT NOT NULL, " +
                        "isbn10 TEXT, isbn13 TEXT, year TEXT, coverId INTEGER, $reference)",
                )
                db.execSQL(
                    "CREATE TABLE matching_queue (bookId INTEGER PRIMARY KEY NOT NULL, status TEXT NOT NULL, " +
                        "candidates TEXT NOT NULL, automatic INTEGER NOT NULL, $reference)",
                )
                db.execSQL(
                    "CREATE TABLE book_authors_new (bookId INTEGER NOT NULL, authorId INTEGER NOT NULL, " +
                        "position INTEGER NOT NULL, overridden INTEGER NOT NULL, " +
                        "PRIMARY KEY(bookId, authorId, overridden), " +
                        "$reference, FOREIGN KEY(authorId) REFERENCES authors(id) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL(
                    "INSERT INTO book_authors_new SELECT bookId, authorId, position, overridden FROM book_authors",
                )
                db.execSQL("DROP TABLE book_authors")
                db.execSQL("ALTER TABLE book_authors_new RENAME TO book_authors")
                db.execSQL("CREATE INDEX index_book_authors_authorId ON book_authors(authorId)")
            }
        }

    @Suppress("MagicNumber")
    val FROM_10_TO_11 =
        object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reading_sessions ADD COLUMN manualPositionDelta INTEGER")
            }
        }

    @Suppress("MagicNumber")
    val FROM_9_TO_10 =
        object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE read_throughs ADD COLUMN endZoneOffsetSeconds INTEGER")
                db.execSQL(
                    """
                    UPDATE read_throughs SET endZoneOffsetSeconds = COALESCE((
                        SELECT s.zoneOffsetSeconds FROM reading_sessions s
                        WHERE s.readThroughId = read_throughs.id AND s.startedAt <= read_throughs.endedAt
                              AND s.browsing = 0
                        ORDER BY s.startedAt DESC, s.id DESC LIMIT 1
                    ), 0) WHERE endedAt IS NOT NULL
                    """.trimIndent(),
                )
            }
        }

    @Suppress("MagicNumber")
    val FROM_8_TO_9 =
        object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE highlights ADD COLUMN underline INTEGER NOT NULL DEFAULT 0")
            }
        }

    @Suppress("MagicNumber")
    val FROM_7_TO_8 =
        object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS highlights (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        bookId INTEGER NOT NULL,
                        locator TEXT NOT NULL,
                        text TEXT NOT NULL,
                        color TEXT NOT NULL,
                        note TEXT,
                        totalProgression REAL NOT NULL,
                        createdAt INTEGER NOT NULL,
                        updatedAt INTEGER NOT NULL,
                        FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_highlights_bookId ON highlights (bookId)")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_highlights_bookId_locator ON highlights (bookId, locator)",
                )
            }
        }

    @Suppress("MagicNumber") // Literal schema versions identify this migration.
    val FROM_6_TO_7 =
        object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) = OrganizationMigration.create(db)
        }

    val FROM_1_TO_2 =
        object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `pending_root_removals` " +
                        "(`treeUri` TEXT NOT NULL, PRIMARY KEY(`treeUri`))",
                )
            }
        }

    // Literal schema versions keep the upgrade path readable beside its migration.
    @Suppress("MagicNumber")
    val FROM_2_TO_3 =
        object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN lastReadAt INTEGER")
            }
        }

    @Suppress("MagicNumber") // Literal schema versions identify this migration.
    val FROM_3_TO_4 =
        object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN currentLocator TEXT")
                db.execSQL("ALTER TABLE books ADD COLUMN totalProgression REAL NOT NULL DEFAULT 0.0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS bookmarks (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "bookId INTEGER NOT NULL, locator TEXT NOT NULL, totalProgression REAL NOT NULL, " +
                        "label TEXT NOT NULL, createdAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_bookmarks_bookId ON bookmarks(bookId)")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_bookmarks_bookId_locator ON bookmarks(bookId, locator)",
                )
            }
        }

    @Suppress("MagicNumber") // Literal schema versions identify this migration.
    val FROM_4_TO_5 =
        object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN rating REAL")
                db.execSQL("ALTER TABLE books ADD COLUMN favorite INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE books ADD COLUMN review TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS read_throughs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "bookId INTEGER NOT NULL, startedAt INTEGER NOT NULL, endedAt " +
                        "INTEGER, outcome TEXT NOT NULL, " +
                        "finishPromptShown INTEGER NOT NULL, " +
                        "FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_read_throughs_bookId ON read_throughs(bookId)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS reading_sessions (id TEXT NOT NULL, bookId INTEGER NOT NULL, " +
                        "readThroughId INTEGER, startedAt INTEGER NOT NULL, endedAt INTEGER NOT NULL, " +
                        "activeSeconds INTEGER NOT NULL, startLocator TEXT, endLocator TEXT, " +
                        "startProgression REAL NOT NULL, endProgression REAL NOT NULL, pagesTurned INTEGER NOT NULL, " +
                        "startPosition INTEGER, endPosition INTEGER, browsing INTEGER NOT NULL, " +
                        "zoneOffsetSeconds INTEGER NOT NULL, finalized INTEGER NOT NULL, PRIMARY KEY(id), " +
                        "FOREIGN KEY(bookId) REFERENCES books(id) ON UPDATE NO ACTION ON DELETE CASCADE, " +
                        "FOREIGN KEY(readThroughId) REFERENCES read_throughs(id) ON UPDATE " +
                        "NO ACTION ON DELETE CASCADE)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_reading_sessions_bookId ON reading_sessions(bookId)")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_reading_sessions_readThroughId ON " +
                        "reading_sessions(readThroughId)",
                )
            }
        }

    @Suppress("MagicNumber") // Literal schema versions identify this migration.
    val FROM_5_TO_6 =
        object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reading_sessions ADD COLUMN minimumSessionSeconds INTEGER NOT NULL DEFAULT 60")
            }
        }
}
