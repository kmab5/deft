@file:OptIn(org.readium.r2.shared.ExperimentalReadiumApi::class)

package com.kmab.deft.feature.reader

import android.app.Application
import android.net.Uri
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.fragment.app.FragmentActivity
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.database.entity.BookFileEntity
import com.kmab.deft.core.database.entity.BookmarkEntity
import com.kmab.deft.core.datastore.ConversionSettingsRepository
import com.kmab.deft.core.datastore.LibrarySettingsRepository
import com.kmab.deft.core.datastore.ReaderSettingsRepository
import com.kmab.deft.core.datastore.TrackingSettingsRepository
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.ReaderPreferences
import com.kmab.deft.core.model.ReaderThemes
import com.kmab.deft.feature.readersettings.ReaderFontRepository
import com.kmab.deft.library.notes.NotesRepository
import com.kmab.deft.library.scanner.BookPreparation
import com.kmab.deft.library.scanner.BookRepository
import com.kmab.deft.library.scanner.ReaderBookPreparation
import com.kmab.deft.library.scanner.SafDocumentTree
import com.kmab.deft.library.scanner.ScannerModule
import com.kmab.deft.tracking.ReadThroughRepository
import com.kmab.deft.tracking.SessionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.security.MessageDigest
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReaderNavigatorAttachmentTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun ordinaryBookWithoutBookmarksAttachesAndReattachesReader() = openReader(false, false)

    @Test fun ordinaryBookWithBookmarksAttachesAndReattachesReader() = openReader(true, false)

    @Test fun bookmarkFromNotesLaunchesItsLocatorAndAttachesReader() = openReader(true, true)

    @Test fun textBookOpensInTheSameNavigatorWithItsOriginalIdentity() = openReader(false, false, BookFormat.TXT)

    @Test fun reconvertedTextResumesByTotalProgressEvenWhenTheOldHrefStillExists() =
        openReader(false, false, BookFormat.TXT, STALE_LOCATION)

    @Test fun unresolvedImportedHighlightRetainsItsNegativeIdAfterReconversion() {
        val request = JSONObject(STALE_LOCATION).put("deftSourceHighlight", -42L).toString()
        openReader(false, false, BookFormat.TXT, request)
    }

    @Test fun zippedFictionBookOpensInTheSameNavigator() = openReader(false, false, BookFormat.FB2)

    @Test fun kindleEditionsOpenUsingTheirOriginalFormats() {
        listOf(BookFormat.MOBI, BookFormat.AZW, BookFormat.AZW3).forEach { openReader(false, false, it) }
    }

    private fun assertStaleLocation(
        session: ReaderSession,
        request: String,
    ) {
        val expected = JSONObject(request).optLong("deftSourceHighlight").takeUnless { it == 0L }
        assertEquals(expected, session.initialReattachment)
        val finalChapter =
            session.opened.publication.readingOrder
                .last()
                .href
                .toString()
        assertEquals(finalChapter, session.initialLocator?.href.toString())
    }

    private fun openReader(
        withBookmark: Boolean,
        fromBookmark: Boolean,
        format: BookFormat = BookFormat.EPUB,
        staleRequest: String? = null,
    ) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build()
        val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup().visible()
        var renderer: ReaderNavigator? = null
        try {
            val book = insertBook(app, db, withBookmark, format)
            val dependencies = readerDependencies(app, db, scope)
            val model = dependencies.first
            val launcher = dependencies.second
            controller.get().viewModelStore.put("reader", model)
            when {
                fromBookmark -> launcher.openAt(book, BOOKMARK)
                staleRequest != null -> launcher.openAt(book, staleRequest)
                else -> launcher.open(book)
            }
            val deadline = System.nanoTime() + OPEN_TIMEOUT_NANOS
            while (shadowOf(app).peekNextStartedActivity() == null && System.nanoTime() < deadline) {
                shadowOf(Looper.getMainLooper()).idle()
                Thread.sleep(10)
            }
            val intent = requireNotNull(shadowOf(app).nextStartedActivity)
            assertEquals(ReaderActivity::class.java.name, intent.component?.className)
            assertEquals(book, intent.getLongExtra(ReaderLauncher.BOOK_ID, -1))
            model.open(book, intent.getStringExtra(ReaderLauncher.LOCATOR))
            awaitOpened(model, if (withBookmark) 1 else 0)
            val session = requireNotNull(model.state.value.session)
            assertEquals(book, session.bookId)
            if (format.needsConversion) assertNotNull(session.converterVersion)
            if (staleRequest != null) assertStaleLocation(session, staleRequest)
            if (fromBookmark) assertEquals("EPUB/two.xhtml", session.initialLocator?.href.toString())
            val host = FrameLayout(controller.get()).apply { id = View.generateViewId() }
            controller.get().setContentView(host)
            renderer = ReaderNavigator(controller.get(), model, session) {}
            assertAttachment(renderer, controller.get(), host)
            renderer.detach()
            assertTrue(
                controller
                    .get()
                    .supportFragmentManager.fragments
                    .isEmpty(),
            )
            assertAttachment(renderer, controller.get(), host)
        } finally {
            renderer?.detach()
            controller.pause().stop().destroy()
            runBlocking { scope.coroutineContext.job.cancelAndJoin() }
            db.close()
        }
    }

    private fun assertAttachment(
        renderer: ReaderNavigator,
        activity: FragmentActivity,
        host: FrameLayout,
    ) {
        renderer.attach(host, ReaderPreferences(), ReaderThemes.builtIn.first())
        val fragment = activity.supportFragmentManager.findFragmentByTag("deft-epub") as EpubNavigatorFragment
        assertTrue(fragment.isAdded)
        assertNotNull(fragment.viewModelStore)
        assertSame(host, fragment.requireView().parent)
        renderer.attach(host, ReaderPreferences(), ReaderThemes.builtIn.first())
        assertSame(fragment, activity.supportFragmentManager.findFragmentByTag("deft-epub"))
    }

    private fun awaitOpened(
        model: ReaderViewModel,
        bookmarks: Int,
    ) {
        val deadline = System.nanoTime() + OPEN_TIMEOUT_NANOS
        while (System.nanoTime() < deadline &&
            (model.state.value.loading || model.state.value.bookmarks.size != bookmarks)
        ) {
            shadowOf(Looper.getMainLooper()).idle()
            if (model.state.value.error != null) break
            Thread.sleep(10)
        }
        assertFalse("Reader did not finish opening: ${model.state.value}", model.state.value.loading)
        assertEquals(null, model.state.value.error)
        assertEquals(bookmarks, model.state.value.bookmarks.size)
    }

    private fun readerDependencies(
        app: Application,
        db: AppDatabase,
        scope: CoroutineScope,
    ): Pair<ReaderViewModel, ReaderLauncher> {
        val store = PreferenceDataStoreFactory.create(scope = scope) { temporary.root.resolve("reader.preferences_pb") }
        val settings = ReaderSettingsRepository(store)
        val trackingSettings = TrackingSettingsRepository(store)
        val books = BookRepository(db)
        val tracking =
            ReaderTracking(SessionRepository(db), ReadThroughRepository(db), trackingSettings, scope, ReadingTime::now)
        val launcher = ReaderLauncher(app, settings, books)
        val model =
            ReaderViewModel(
                app,
                books,
                settings,
                LibrarySettingsRepository(store),
                ReaderFontRepository(app, settings),
                ReaderPositionWriter(books),
                ReaderEvents(tracking),
                tracking,
                trackingSettings,
                launcher,
                NotesRepository(db),
                com.kmab.deft.tracking
                    .StatsRepository(db, trackingSettings),
                ReaderBookPreparation(
                    BookPreparation(
                        ScannerModule.extractors(app),
                        ScannerModule.cache(app),
                        SafDocumentTree(app),
                        ConversionSettingsRepository(store),
                    ),
                ),
            )
        return model to launcher
    }

    private fun kindleFixture(name: String): ByteArray =
        requireNotNull(javaClass.getResourceAsStream("/mobi/sample-$name.mobi")).use { it.readBytes() }

    private fun insertBook(
        app: Application,
        db: AppDatabase,
        withBookmark: Boolean,
        format: BookFormat,
    ): Long =
        runBlocking {
            val name = if (format == BookFormat.FB2) "book.fb2.zip" else "book.${format.extensions.first()}"
            val bytes =
                when (format) {
                    BookFormat.TXT -> "Chapter 1\n\nFirst paragraph.\n\nChapter 2\n\nLast paragraph.".toByteArray()
                    BookFormat.FB2 -> zippedFictionBook()
                    BookFormat.MOBI -> kindleFixture("cp1252")
                    BookFormat.AZW -> kindleFixture("ncx")
                    BookFormat.AZW3 -> kindleFixture("obfuscated-fonts")
                    else -> navigatorEpubBytes()
                }
            val uri =
                if (format.needsConversion) {
                    Uri.fromFile(temporary.newFile(name).apply { writeBytes(bytes) })
                } else {
                    Uri.parse("content://reader-attachment/$name").also {
                        shadowOf(app.contentResolver).registerInputStream(it, bytes.inputStream())
                    }
                }
            val id =
                db.bookDao().insert(
                    BookEntity(
                        contentHash =
                            MessageDigest
                                .getInstance(
                                    "SHA-256",
                                ).digest(bytes)
                                .joinToString("") { "%02x".format(it) },
                        format = format,
                        title = "Attachment fixture",
                        sortTitle = "attachment fixture",
                        addedAt = Instant.EPOCH,
                    ),
                )
            db.bookFileDao().insert(
                BookFileEntity(
                    bookId = id,
                    rootUri = "content://reader-attachment",
                    uri = uri.toString(),
                    displayPath = name,
                    size = bytes.size.toLong(),
                    lastModified = 0,
                    missing = false,
                    lastSeenAt = Instant.EPOCH,
                ),
            )
            if (withBookmark) {
                db.bookmarkDao().insert(
                    BookmarkEntity(
                        bookId = id,
                        locator = BOOKMARK,
                        totalProgression = 0.5,
                        label = "Second chapter",
                        createdAt = Instant.EPOCH,
                    ),
                )
            }
            id
        }
}

private const val OPEN_TIMEOUT_NANOS = 10_000_000_000L
private const val BOOKMARK =
    """{"href":"EPUB/two.xhtml","type":"application/xhtml+xml",""" +
        """"locations":{"progression":0.0}}"""

private fun zippedFictionBook(): ByteArray {
    val bytes = java.io.ByteArrayOutputStream()
    java.util.zip.ZipOutputStream(bytes).use {
        it.putNextEntry(java.util.zip.ZipEntry("book.fb2"))
        it.write(
            (
                """<FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">""" +
                    "<description><title-info><book-title>Fixture</book-title>" +
                    "<lang>en</lang></title-info></description>" +
                    "<body><section><title><p>Arrival</p></title><p>First paragraph.</p></section></body></FictionBook>"
            ).toByteArray(),
        )
        it.closeEntry()
    }
    return bytes.toByteArray()
}

private const val STALE_LOCATION =
    """{"href":"EPUB/chapter-1.xhtml","type":"application/xhtml+xml",""" +
        """"locations":{"totalProgression":1.0,"deftConverterVersion":99}}"""
