package com.kmab.deft.core.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TrackingMigrationTest {
    @Test fun versionFourKeepsBooksLocatorsAndBookmarksWithEmptyTracking() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val name = "tracking-migration-test.db"
            context.deleteDatabase(name)
            createDatabase(context, name, 4)
            val db =
                Room
                    .databaseBuilder(
                        context,
                        AppDatabase::class.java,
                        name,
                    ).addMigrations(
                        DatabaseMigrations.FROM_4_TO_5,
                        DatabaseMigrations.FROM_5_TO_6,
                        DatabaseMigrations.FROM_6_TO_7,
                        DatabaseMigrations.FROM_7_TO_8,
                        DatabaseMigrations.FROM_8_TO_9,
                        DatabaseMigrations.FROM_9_TO_10,
                        DatabaseMigrations.FROM_10_TO_11,
                        DatabaseMigrations.FROM_11_TO_12,
                        DatabaseMigrations.FROM_12_TO_13,
                        DatabaseMigrations.FROM_13_TO_14,
                        DatabaseMigrations.FROM_14_TO_15,
                        DatabaseMigrations.FROM_15_TO_16,
                        DatabaseMigrations.FROM_16_TO_17,
                    ).build()
            try {
                val book = db.bookDao().getById(1)!!
                assertFalse(book.epubCreditsIndexed)
                assertFalse(book.contributorsEdited)
                assertEquals("kept-locator", book.currentLocator)
                assertEquals(0.7, book.totalProgression, 0.0)
                assertTrue(book.ignored)
                assertNull(book.rating)
                assertFalse(book.favorite)
                assertNull(book.review)
                assertEquals(
                    "kept bookmark",
                    db
                        .bookmarkDao()
                        .observeForBook(1)
                        .first()
                        .single()
                        .label,
                )
                assertTrue(db.trackingDao().getReadThroughs(1).isEmpty())
                assertTrue(db.trackingDao().getSessions(1).isEmpty())
            } finally {
                db.close()
                context.deleteDatabase(name)
            }
        }

    @Test fun versionFiveKeepsTheOriginalMinimumForExistingSessions() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val name = "session-minimum-migration-test.db"
            context.deleteDatabase(name)
            createDatabase(context, name, 5)
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
                old.execSQL(
                    "INSERT INTO read_throughs (id, bookId, startedAt, outcome, finishPromptShown) " +
                        "VALUES (1, 1, 0, 'IN_PROGRESS', 0)",
                )
                old.execSQL(
                    "INSERT INTO reading_sessions (id, bookId, readThroughId, startedAt, endedAt, activeSeconds, " +
                        "startProgression, endProgression, pagesTurned, browsing, " +
                        "zoneOffsetSeconds, finalized) VALUES " +
                        "('accepted', 1, 1, 0, 60000, 60, 0, 0, 0, 0, 0, 1), " +
                        "('short', 1, 1, 0, 30000, 30, 0, 0, 0, 0, 0, 0)",
                )
            }
            val db =
                Room
                    .databaseBuilder(context, AppDatabase::class.java, name)
                    .addMigrations(
                        DatabaseMigrations.FROM_5_TO_6,
                        DatabaseMigrations.FROM_6_TO_7,
                        DatabaseMigrations.FROM_7_TO_8,
                        DatabaseMigrations.FROM_8_TO_9,
                        DatabaseMigrations.FROM_9_TO_10,
                        DatabaseMigrations.FROM_10_TO_11,
                        DatabaseMigrations.FROM_11_TO_12,
                        DatabaseMigrations.FROM_12_TO_13,
                        DatabaseMigrations.FROM_13_TO_14,
                        DatabaseMigrations.FROM_14_TO_15,
                        DatabaseMigrations.FROM_15_TO_16,
                        DatabaseMigrations.FROM_16_TO_17,
                    ).build()
            try {
                val sessions = db.trackingDao().getSessions(1)
                assertEquals(listOf("accepted", "short"), sessions.map { it.id })
                assertEquals(listOf(60, 60), sessions.map { it.minimumSessionSeconds })
                assertTrue(sessions.first().finalized)
                assertFalse(sessions.last().finalized)
                db.trackingDao().discardInterruptedShortSessions()
                db.trackingDao().finalizeInterruptedSessions()
                assertEquals(
                    "accepted",
                    db
                        .trackingDao()
                        .getSessions(1)
                        .single()
                        .id,
                )
            } finally {
                db.close()
                context.deleteDatabase(name)
            }
        }

    @Test fun versionNinePreservesRecordedFinishOffsetsAndUsesUtcWithoutSessions() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val name = "finish-offset-migration.db"
            context.deleteDatabase(name)
            createDatabase(context, name, 9)
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
                old.execSQL(
                    "INSERT INTO read_throughs VALUES (1, 1, 0, 60000, 'FINISHED', 0), " +
                        "(2, 1, 0, 60000, 'ABANDONED', 0), (3, 1, 0, NULL, 'IN_PROGRESS', 0)",
                )
                old.execSQL(
                    "INSERT INTO reading_sessions (id, bookId, readThroughId, startedAt, endedAt, activeSeconds, " +
                        "startProgression, endProgression, pagesTurned, browsing, zoneOffsetSeconds, finalized) " +
                        "VALUES ('linked', 1, 1, 0, 60000, 60, 0, 1, 1, 0, -14400, 1)",
                )
            }
            val db =
                Room
                    .databaseBuilder(context, AppDatabase::class.java, name)
                    .addMigrations(
                        DatabaseMigrations.FROM_9_TO_10,
                        DatabaseMigrations.FROM_10_TO_11,
                        DatabaseMigrations.FROM_11_TO_12,
                        DatabaseMigrations.FROM_12_TO_13,
                        DatabaseMigrations.FROM_13_TO_14,
                        DatabaseMigrations.FROM_14_TO_15,
                        DatabaseMigrations.FROM_15_TO_16,
                        DatabaseMigrations.FROM_16_TO_17,
                    ).build()
            try {
                val reads = db.trackingDao().getReadThroughs(1).associateBy { it.id }
                assertEquals(-14400, reads.getValue(1).endZoneOffsetSeconds)
                assertEquals(0, reads.getValue(2).endZoneOffsetSeconds)
                assertNull(reads.getValue(3).endZoneOffsetSeconds)
            } finally {
                db.close()
                context.deleteDatabase(name)
            }
        }

    @Test fun versionTenPreservesLegacySessionEndpointsAndManualTurnCounts() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val name = "manual-distance-migration.db"
            context.deleteDatabase(name)
            createDatabase(context, name, 10)
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
                old.execSQL(
                    "INSERT INTO reading_sessions (id, bookId, startedAt, endedAt, activeSeconds, " +
                        "startProgression, endProgression, pagesTurned, startPosition, endPosition, " +
                        "browsing, zoneOffsetSeconds, finalized) " +
                        "VALUES ('legacy', 1, 0, 60000, 60, 0, 1, 3, 1, 950, 0, 0, 1)",
                )
            }
            val db =
                Room
                    .databaseBuilder(context, AppDatabase::class.java, name)
                    .addMigrations(
                        DatabaseMigrations.FROM_10_TO_11,
                        DatabaseMigrations.FROM_11_TO_12,
                        DatabaseMigrations.FROM_12_TO_13,
                        DatabaseMigrations.FROM_13_TO_14,
                        DatabaseMigrations.FROM_14_TO_15,
                        DatabaseMigrations.FROM_15_TO_16,
                        DatabaseMigrations.FROM_16_TO_17,
                    ).build()
            try {
                val session = db.trackingDao().getSessions(1).single()
                assertNull(session.manualPositionDelta)
                assertEquals(950, session.endPosition)
                assertEquals(3, session.pagesTurned)
                assertEquals(60L, session.activeSeconds)
            } finally {
                db.close()
                context.deleteDatabase(name)
            }
        }

    @Test fun versionElevenGetsEmptyEditionMatchesAndPreservesLocalBook() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val name = "matching-migration.db"
            context.deleteDatabase(name)
            createDatabase(context, name, 11)

            val db = DatabaseModule.open(context, name)
            try {
                assertEquals("Kept", db.bookDao().getById(1)?.title)
                db.openHelper.readableDatabase.query("SELECT count(*) FROM edition_matches").use {
                    it.moveToFirst()
                    assertEquals(0, it.getInt(0))
                }
            } finally {
                db.close()
            }
            context.deleteDatabase(name)
            Unit
        }

    @Test fun m7MigrationPreservesPositionAndDefaultsPerBookView() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val name = "fixed-migration.db"
            context.deleteDatabase(name)
            createDatabase(context, name, 12)
            val db = DatabaseModule.open(context, name)
            try {
                val book = requireNotNull(db.bookDao().getById(1))
                assertFalse(book.epubCreditsIndexed)
                assertFalse(book.contributorsEdited)
                assertEquals("kept-locator", book.currentLocator)
                assertEquals(null, book.readerPrefsJson)
                db.bookDao().saveReaderPreferences(1, "{}")
                assertEquals("{}", db.bookDao().getById(1)?.readerPrefsJson)
            } finally {
                db.close()
                context.deleteDatabase(name)
            }
            Unit
        }

    private fun createDatabase(
        context: Context,
        name: String,
        version: Int,
    ) {
        val schema =
            JSONObject(
                File("schemas/com.kmab.deft.core.database.AppDatabase/$version.json").readText(),
            ).getJSONObject("database")
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
            val entities = schema.getJSONArray("entities")
            for (index in 0 until entities.length()) {
                val entity = entities.getJSONObject(index)
                val table = entity.getString("tableName")
                old.execSQL(entity.getString("createSql").replace("${'$'}{TABLE_NAME}", table))
                val indices = entity.optJSONArray("indices") ?: JSONArray()
                for (i in 0 until indices.length()) {
                    old.execSQL(
                        indices.getJSONObject(i).getString("createSql").replace("${'$'}{TABLE_NAME}", table),
                    )
                }
            }
            old.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            old.execSQL("INSERT INTO room_master_table VALUES(42, ?)", arrayOf(schema.getString("identityHash")))
            old.execSQL(
                "INSERT INTO books (id, contentHash, format, title, sortTitle, " +
                    "drmProtected, ignored, addedAt, currentLocator, totalProgression) " +
                    "VALUES (1, 'hash', 'EPUB', 'Kept', 'kept', 0, 1, 0, 'kept-locator', 0.7)",
            )
            old.execSQL(
                "INSERT INTO bookmarks (id, bookId, locator, totalProgression, label, " +
                    "createdAt) VALUES (1, 1, 'bookmark', 0.2, 'kept bookmark', 0)",
            )
            old.version = version
        }
    }
}
