package com.kmab.deft.data.backup

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.DatabaseModule
import com.kmab.deft.core.database.entity.BookContributorEntity
import com.kmab.deft.core.database.entity.BookIdentifierEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupRoundTripTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun migratesFixtureAndMakesPortableBackupWithDeferredGrants() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            installFixture(context, "deft-backup-v1.zip")
            val path = File(context.filesDir, "datastore/library.preferences_pb")
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val prefs = PreferenceDataStoreFactory.create(scope = scope) { path }
            val db = DatabaseModule.open(context, "deft.db")
            try {
                val book = requireNotNull(db.bookDao().findByHash("a".repeat(64)))
                assertOriginalFixture(db, book)
                val goal = intPreferencesKey("annual_book_goal")
                val secret = stringPreferencesKey("provider_token")
                assertEquals(12, prefs.data.first()[goal])
                val cacheLimit = intPreferencesKey("conversion_limit_mib")
                val background = booleanPreferencesKey("conversion_background")
                assertNull(prefs.data.first()[cacheLimit])
                prefs.edit {
                    it[secret] = "excluded test value"
                    it[cacheLimit] = 256
                    it[background] = false
                }
                val repo = BackupRepository(context, db, prefs) { error("No folder grant requested") }
                assertEquals("Books", repo.outstanding().single().name)
                val zip = temp.newFile("manual.zip")
                db.bookDao().update(book.copy(review = "Latest committed review"))
                val (view, pageNote) = seedFixedReading(db, book.id)
                val identifier = BookIdentifierEntity(book.id, "royalroad", "fiction", "serial", "321")
                val contributor = BookContributorEntity(book.id, 0, "translator", "Example Translator")
                db.metadataDao().insertIdentifier(identifier)
                db.metadataDao().insertContributor(contributor)
                seedConvertedReading(db, book)
                repo.save(Uri.fromFile(zip))
                ZipFile(zip).use { archive ->
                    assertFalse(archive.entries().asSequence().any { it.name.endsWith(".epub") })
                }
                val preview = repo.inspect(Uri.fromFile(zip))
                assertEquals(2, preview.info.books)
                val copy = DatabaseModule.open(context, File(preview.stage, "new/deft.db").path)
                try {
                    assertRestoredReading(copy, book.id, view, pageNote)
                    assertRestoredConvertedBook(copy)
                    assertTrue(identifier in copy.metadataDao().identifiers(book.id))
                    assertEquals(listOf(contributor), copy.metadataDao().contributors(book.id))
                } finally {
                    copy.close()
                }
                val check = temp.newFile("check.preferences_pb")
                File(preview.stage, "new/settings.pb").copyTo(check, overwrite = true)
                assertRestoredPreferences(scope, check)
                assertEquals("Books", readFolders(File(preview.stage, "new/$DEFERRED_FOLDERS")).single().name)
                assertFalse(BackupRecovery.pending(context).exists())
                assertThrows(Exception::class.java) { runBlocking { repo.inspect(Uri.fromFile(check)) } }
                assertEquals(2, db.openHelper.readableDatabase.bookCount())
                assertTrue(preview.stage.deleteRecursively())
            } finally {
                db.close()
                scope.cancel()
            }
        }

    private suspend fun assertRestoredPreferences(
        scope: CoroutineScope,
        check: File,
    ) {
        val restored = PreferenceDataStoreFactory.create(scope = scope) { check }.data.first()
        assertEquals(12, restored[intPreferencesKey("annual_book_goal")])
        assertNull(restored[stringPreferencesKey("provider_token")])
        assertEquals(256, restored[intPreferencesKey("conversion_limit_mib")])
        assertEquals(false, restored[booleanPreferencesKey("conversion_background")])
    }

    @Test
    fun restoringWithFoldersPromptsOnceAndDeferringPreservesGrantsToReconnect() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        installFixture(context, "deft-backup-v1.zip")
        assertEquals(1, pendingFolderPrompt(context))
        dismissFolderPrompt(context)
        BackupRecovery.applyPending(context)
        assertEquals(0, pendingFolderPrompt(context))
        assertEquals(1, readFolders(File(context.filesDir, DEFERRED_FOLDERS)).size)
    }

    @Test
    fun restoresMilestoneSevenFixtureWithEditionCategoryHistoryAndFont() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        installFixture(context, "deft-backup-m7.zip")
        val db = DatabaseModule.open(context, "deft.db")
        try {
            val sql = db.openHelper.readableDatabase
            sql.query("SELECT readerPrefsJson FROM books").use {
                assertTrue(it.moveToFirst())
                assertTrue(it.isNull(0))
            }
            listOf("edition_matches", "category_members", "reading_sessions", "bookmarks").forEach { table ->
                sql.query("SELECT count(*) FROM $table").use {
                    assertTrue(it.moveToFirst())
                    assertEquals(1, it.getInt(0))
                }
            }
            // Fixture contains the repository's existing OFL Literata preview font.
            val fonts = File(context.filesDir, "reader-fonts")
            assertTrue(fonts.listFiles().orEmpty().any { it.extension == "ttf" && it.length() > 0 })
        } finally {
            db.close()
        }
    }

    private suspend fun assertRestoredConvertedBook(copy: AppDatabase) {
        val converted = requireNotNull(copy.bookDao().findByHash("c".repeat(64)))
        assertEquals(
            "Converted passage",
            copy
                .highlightDao()
                .observeForBook(converted.id)
                .first()
                .single()
                .text,
        )
        assertEquals(TXT_OPTIONS, converted.readerPrefsJson)
        assertEquals(CONVERTED_LOCATOR, converted.currentLocator)
        assertEquals(0.6, converted.totalProgression, 0.001)
    }

    private suspend fun assertOriginalFixture(
        db: AppDatabase,
        book: com.kmab.deft.core.database.entity.BookEntity,
    ) {
        assertEquals(4.5, requireNotNull(book.rating), 0.01)
        assertEquals("Fixture review", book.review)
        assertTrue(File(requireNotNull(book.coverPath)).isFile)
        assertTrue(
            db
                .bookFileDao()
                .getForBook(book.id)
                .single()
                .missing,
        )
        assertTrue(db.libraryFolderDao().getAll().isEmpty())
        assertFixtureNote(db)
    }

    private suspend fun seedConvertedReading(
        db: AppDatabase,
        book: com.kmab.deft.core.database.entity.BookEntity,
    ) {
        val id =
            db.bookDao().insert(
                book.copy(
                    id = 0,
                    contentHash = "c".repeat(64),
                    format = com.kmab.deft.core.model.BookFormat.TXT,
                    readerPrefsJson = TXT_OPTIONS,
                    currentLocator = CONVERTED_LOCATOR,
                    totalProgression = 0.6,
                ),
            )
        val note =
            db
                .highlightDao()
                .observeForBook(book.id)
                .first()
                .first()
        db.highlightDao().insert(
            note.copy(id = 0, bookId = id, locator = CONVERTED_LOCATOR, text = "Converted passage"),
        )
    }

    private suspend fun assertRestoredReading(
        db: AppDatabase,
        bookId: Long,
        view: String,
        pageNote: String,
    ) {
        val book = requireNotNull(db.bookDao().getById(bookId))
        assertEquals("Latest committed review", book.review)
        assertEquals(view, book.readerPrefsJson)
        val restored = requireNotNull(db.highlightDao().findAt(bookId, pageNote))
        assertEquals("Diagram", restored.note)
        assertEquals("AMBER", restored.color.name)
    }

    private suspend fun seedFixedReading(
        db: AppDatabase,
        bookId: Long,
    ): Pair<String, String> {
        val view =
            """{"continuous":true,"fit":"PAGE","inverted":true,"crop":false,"rtl":true,"horizontal":true,""" +
                """"animateScroll":false,"lineSweep":true,"sweepSeconds":9}"""
        db.bookDao().saveReaderPreferences(bookId, view)
        val pageNote = """{"href":"page/23","locations":{"page":23,"x":0.2,"y":0.8},"noteId":"first"}"""
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO highlights(bookId,locator,text,color,note,totalProgression,createdAt,updatedAt) " +
                "VALUES(?,?,'Page 23','AMBER','Diagram',0.5,0,0)",
            arrayOf<Any>(bookId, pageNote),
        )
        return view to pageNote
    }

    private fun assertFixtureNote(db: AppDatabase) {
        val rows = db.openHelper.readableDatabase.query("SELECT text,note FROM highlights")
        rows.use {
            assertTrue(it.moveToFirst())
            assertEquals("Fixture passage", it.getString(0))
            assertEquals("Fixture note", it.getString(1))
        }
    }

    private fun installFixture(
        context: Context,
        name: String,
    ) {
        val source = temp.newFile("fixture.zip")
        val fixture = requireNotNull(javaClass.getResourceAsStream("/$name"))
        fixture.use { input -> source.outputStream().use(input::copyTo) }
        val pending = BackupRecovery.pending(context).apply { mkdir() }
        val stage = File(pending, "new").apply { mkdir() }
        val info = BackupArchive.unpack(source, stage)
        prepareDatabase(context, stage, info)
        BackupRecovery.applyPending(context)
    }
}

private const val CONVERTED_LOCATOR =
    """{"href":"chapter.xhtml","type":"application/xhtml+xml",""" +
        """"locations":{"totalProgression":0.6,"deftConverterVersion":1}}"""

private const val TXT_OPTIONS = """{"scroll":false,"txt":{"encoding":"windows-1252","joinWrappedLines":true}}"""
