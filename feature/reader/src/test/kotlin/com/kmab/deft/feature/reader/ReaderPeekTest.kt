package com.kmab.deft.feature.reader

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.database.entity.BookFileEntity
import com.kmab.deft.core.datastore.ConversionSettingsRepository
import com.kmab.deft.core.datastore.LibrarySettingsRepository
import com.kmab.deft.core.datastore.ReaderSettingsRepository
import com.kmab.deft.core.datastore.TrackingSettingsRepository
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.FixedMotion
import com.kmab.deft.core.model.FixedPosition
import com.kmab.deft.core.model.ReadingPosition
import com.kmab.deft.feature.readersettings.ReaderFontRepository
import com.kmab.deft.library.notes.NotesRepository
import com.kmab.deft.library.scanner.BookPreparation
import com.kmab.deft.library.scanner.BookRepository
import com.kmab.deft.library.scanner.ReaderBookPreparation
import com.kmab.deft.library.scanner.SafDocumentTree
import com.kmab.deft.library.scanner.ScannerModule
import com.kmab.deft.tracking.ReadThroughRepository
import com.kmab.deft.tracking.SessionRepository
import com.kmab.deft.tracking.StatsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.security.MessageDigest
import java.time.Instant

/** Opening a book from Notes is a peek: the saved place stays put, and is the way back, until the reader reads on. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReaderPeekTest {
    @get:Rule val temporary = TemporaryFolder()

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var db: AppDatabase
    private lateinit var store: DataStore<Preferences>
    private lateinit var books: BookRepository
    private lateinit var settings: ReaderSettingsRepository
    private lateinit var trackingSettings: TrackingSettingsRepository
    private lateinit var tracking: ReaderTracking
    private lateinit var writer: ReaderPositionWriter
    private var flushes = 0

    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        store = PreferenceDataStoreFactory.create(scope = scope) { temporary.root.resolve("reader.preferences_pb") }
        books = BookRepository(db)
        settings = ReaderSettingsRepository(store)
        trackingSettings = TrackingSettingsRepository(store)
        tracking =
            ReaderTracking(SessionRepository(db), ReadThroughRepository(db), trackingSettings, scope, ReadingTime::now)
        writer = ReaderPositionWriter(books)
    }

    @After fun close() =
        runBlocking {
            scope.coroutineContext.job.cancelAndJoin()
            db.close()
        }

    @Test fun noteOpenLeavesTheSavedPlaceUntilAManualTurnAndOffersItAsTheWayBack() {
        val book = insertEpub()
        val other = insertBook("flush", BookFormat.EPUB)
        runBlocking { books.savePosition(book, ReadingPosition(SAVED, 0.0)) }
        val model = readerModel()
        model.open(book, NOTE, peek = true)
        awaitOpened(model)
        val session = requireNotNull(model.state.value.session)
        val note = requireNotNull(session.initialLocator)
        assertEquals("EPUB/two.xhtml", note.href.toString())
        assertEquals("EPUB/one.xhtml", session.peekReturn?.href.toString())
        assertTrue(model.state.value.canReturn)
        assertTrue(model.peeking)

        val token = model.interaction.attachNavigator()
        model.interaction.visibility(true)
        model.interaction.rendered(token, note)
        model.interaction.visibility(false)
        assertEquals(SAVED, savedLocator(book, other))

        model.interaction.visibility(true)
        model.interaction.userInput()
        val next = note.copy(locations = note.locations.copy(progression = 0.5))
        model.interaction.location(token, next)
        assertFalse(model.peeking)
        assertEquals(next.toPosition().locatorJson, savedLocator(book, other))
        assertEquals(
            "EPUB/one.xhtml",
            model.interaction
                .returnPoint()
                ?.href
                .toString(),
        )
        assertFalse(model.state.value.canReturn)
    }

    @Test fun ordinaryOpenAndABookWithoutASavedPlaceSaveOnRenderAsBefore() {
        val book = insertEpub()
        val other = insertBook("flush", BookFormat.EPUB)
        val model = readerModel()
        model.open(book, NOTE, peek = true)
        awaitOpened(model)
        val session = requireNotNull(model.state.value.session)
        val note = requireNotNull(session.initialLocator)
        assertNull(session.peekReturn)
        assertFalse(model.state.value.canReturn)
        assertFalse(model.peeking)

        val token = model.interaction.attachNavigator()
        model.interaction.visibility(true)
        model.interaction.rendered(token, note)
        assertEquals(note.toPosition().locatorJson, savedLocator(book, other))
    }

    @Test fun fixedNoteOpenLeavesTheSavedPageUntilAManualTurnAndOffersItAsTheWayBack() {
        val book = insertBook("fixed", BookFormat.PDF)
        val other = insertBook("flush", BookFormat.PDF)
        val saved = FixedLocator.reading(FixedPosition(SAVED_PAGE), PAGES)
        runBlocking { books.savePosition(book, saved) }
        val model =
            FixedReaderViewModel(
                books,
                NotesRepository(db),
                settings,
                writer,
                tracking,
                ReaderLauncher(app, settings, books),
            )
        runBlocking { model.prepare(book, PAGES, jump = FixedLocator.note(NOTE_PAGE, null, null)) }
        assertEquals(NOTE_PAGE, model.state.value.position.page)
        assertEquals(
            SAVED_PAGE,
            model.state.value.returnTo
                ?.page,
        )
        assertTrue(model.state.value.peeking)

        model.visible(true)
        model.moved(model.state.value.position, FixedMotion.RESTORE)
        val zoomed =
            model.state.value.position
                .copy(zoom = 2f)
        model.moved(zoomed, FixedMotion.INSPECT)
        model.visible(false)
        assertEquals(saved.locatorJson, savedLocator(book, other))

        model.visible(true)
        val turned = FixedPosition(NOTE_PAGE + 1)
        model.moved(turned, FixedMotion.TURN)
        assertFalse(model.state.value.peeking)
        assertEquals(
            SAVED_PAGE,
            model.state.value.returnTo
                ?.page,
        )
        assertEquals(FixedLocator.reading(turned, PAGES).locatorJson, savedLocator(book, other))
    }

    @Test fun fixedReturnToTheSavedPageResumesSavingWithoutATurn() {
        val book = insertBook("fixed", BookFormat.PDF)
        val other = insertBook("flush", BookFormat.PDF)
        runBlocking { books.savePosition(book, FixedLocator.reading(FixedPosition(SAVED_PAGE), PAGES)) }
        val model =
            FixedReaderViewModel(
                books,
                NotesRepository(db),
                settings,
                writer,
                tracking,
                ReaderLauncher(app, settings, books),
            )
        runBlocking { model.prepare(book, PAGES, jump = FixedLocator.note(NOTE_PAGE, null, null)) }
        model.visible(true)
        model.moved(model.state.value.position, FixedMotion.RESTORE)
        val elsewhere = FixedPosition(NOTE_PAGE + 2)
        model.moved(elsewhere, FixedMotion.JUMP)
        assertTrue(model.state.value.peeking)
        val back = FixedPosition(SAVED_PAGE, zoom = 2f)
        model.moved(back, FixedMotion.JUMP)
        assertFalse(model.state.value.peeking)
        assertEquals(FixedLocator.reading(back, PAGES).locatorJson, savedLocator(book, other))
    }

    /** Writes are serial, so a marker landing for another book proves every earlier save has been applied. */
    private fun savedLocator(
        book: Long,
        other: Long,
    ): String? =
        runBlocking {
            val marker = ReadingPosition("""{"href":"flush-${++flushes}"}""", 0.0)
            writer.save(other, marker)
            withTimeout(WAIT_MILLIS) {
                while (db.bookDao().getById(other)?.currentLocator != marker.locatorJson) delay(POLL_MILLIS)
            }
            db.bookDao().getById(book)?.currentLocator
        }

    private fun awaitOpened(model: ReaderViewModel) {
        val deadline = System.nanoTime() + WAIT_MILLIS * NANOS_PER_MILLI
        while (System.nanoTime() < deadline && model.state.value.loading) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(POLL_MILLIS)
        }
        assertFalse("Reader did not finish opening: ${model.state.value}", model.state.value.loading)
        assertNull(model.state.value.error)
    }

    private fun readerModel(): ReaderViewModel =
        ReaderViewModel(
            app,
            books,
            settings,
            LibrarySettingsRepository(store),
            ReaderFontRepository(app, settings),
            writer,
            ReaderEvents(tracking),
            tracking,
            trackingSettings,
            ReaderLauncher(app, settings, books),
            NotesRepository(db),
            StatsRepository(db, trackingSettings),
            ReaderBookPreparation(
                BookPreparation(
                    ScannerModule.extractors(app),
                    ScannerModule.cache(app),
                    SafDocumentTree(app),
                    ConversionSettingsRepository(store),
                ),
            ),
        )

    private fun insertEpub(): Long {
        val bytes = navigatorEpubBytes()
        val uri = Uri.parse("content://reader-peek/book.epub")
        shadowOf(app.contentResolver).registerInputStream(uri, bytes.inputStream())
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val id = insertBook(hash, BookFormat.EPUB)
        runBlocking {
            db.bookFileDao().insert(
                BookFileEntity(
                    bookId = id,
                    rootUri = "content://reader-peek",
                    uri = uri.toString(),
                    displayPath = "book.epub",
                    size = bytes.size.toLong(),
                    lastModified = 0,
                    missing = false,
                    lastSeenAt = Instant.EPOCH,
                ),
            )
        }
        return id
    }

    private fun insertBook(
        hash: String,
        format: BookFormat,
    ): Long =
        runBlocking {
            db.bookDao().insert(
                BookEntity(
                    contentHash = hash,
                    format = format,
                    title = "Peek fixture",
                    sortTitle = "peek fixture",
                    addedAt = Instant.EPOCH,
                ),
            )
        }
}

private const val WAIT_MILLIS = 10_000L
private const val POLL_MILLIS = 10L
private const val NANOS_PER_MILLI = 1_000_000L
private const val PAGES = 10
private const val SAVED_PAGE = 2
private const val NOTE_PAGE = 6
private const val SAVED =
    """{"href":"EPUB/one.xhtml","type":"application/xhtml+xml",""" +
        """"locations":{"progression":0.0}}"""
private const val NOTE =
    """{"href":"EPUB/two.xhtml","type":"application/xhtml+xml",""" +
        """"locations":{"progression":0.0}}"""
