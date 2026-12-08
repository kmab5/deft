package com.kmab.deft.library.scanner

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.common.ContentHasher
import com.kmab.deft.core.common.TimeSource
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.LibraryFolderEntity
import com.kmab.deft.core.datastore.LibrarySettingsRepository
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.ContentHash
import com.kmab.deft.format.epub.EpubMetadataExtractor
import com.kmab.deft.format.epub.TestEpubBuilder
import com.kmab.deft.library.organization.OrganizationRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenedBookTest {
    @get:Rule val temp = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val settings by lazy {
        val file = temp.newFolder().resolve("settings.preferences_pb")
        LibrarySettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { file })
    }
    private val time = TimeSource { Instant.parse("2026-12-01T10:00:00Z") }
    private val tree = FakeDocumentTree()
    private val documents = SentDocuments()
    private val access = GrantAccess()
    private val organization = OrganizationRepository(db)
    private val scanner =
        LibraryScanner(
            tree,
            ContentHasher(),
            MetadataExtractorRegistry(setOf(EpubMetadataExtractor())),
            object : CoverStore {
                override suspend fun save(
                    hash: ContentHash,
                    image: ByteArray,
                ): String? = null
            },
            db,
            time,
        )
    private val importer by lazy { OpenedBookImporter(documents, scanner, db, settings, organization) }
    private val runner by lazy { ScanRunner(db, scanner, settings, time, ScanCoordination(), access, organization) }
    private val files get() = db.bookFileDao()

    @After fun close() {
        db.close()
        scope.cancel()
    }

    /** A file another app sends: present in the provider, outside every library folder. */
    private fun send(
        uri: String,
        bytes: ByteArray = uri.toByteArray(),
        name: String? = "$uri.epub",
        type: String? = "application/epub+zip",
    ) {
        tree.put(uri, root = OPENED_FILES_ROOT, bytes = bytes)
        documents.sent[uri] = OpenedDocument(uri, name, type, bytes.size.toLong(), 1)
    }

    private suspend fun addFolder(root: String) =
        db.libraryFolderDao().insert(LibraryFolderEntity(root, root, Instant.EPOCH))

    private suspend fun open(uri: String) = importer.open(uri, null)

    private suspend fun bookId(uri: String) = (open(uri) as OpenedBookResult.Ready).bookId

    @Test fun formatComesFromTheNameThenABookMimeType() {
        assertEquals(BookFormat.EPUB, openedFormat("Book.EPUB", "application/octet-stream"))
        assertEquals(BookFormat.FB2, openedFormat("Story.fb2.zip", "application/zip"))
        assertEquals(BookFormat.AZW3, openedFormat("Novel.azw3", "application/octet-stream"))
        assertEquals(BookFormat.PDF, openedFormat(null, "application/pdf"))
        assertEquals(BookFormat.MOBI, openedFormat("download", "application/x-mobipocket-ebook; charset=binary"))
        assertEquals(BookFormat.DJVU, openedFormat("scan", "Image/X-DjVu"))
        assertNull(openedFormat("photo.jpg", "application/octet-stream"))
        assertNull(openedFormat("holiday.zip", "application/zip"))
        assertNull(openedFormat(null, "application/x-zip-compressed"))
        assertNull(openedFormat(null, null))
    }

    @Test fun nonBookIsDeclinedWithoutReadingOrStoringAnything() =
        runBlocking {
            send("archive", name = "holiday.zip", type = "application/zip")
            assertEquals(OpenedBookResult.Unsupported, open("archive"))
            assertEquals(0, tree.opens)
            assertTrue(files.getAll().isEmpty())
            assertTrue(documents.kept.isEmpty())
        }

    @Test fun newFileIsAddedOnceAndOpenedWhereverItCameFrom() =
        runBlocking {
            send("sent", name = "Sent Book.epub", type = "application/octet-stream")
            val id = bookId("sent")
            val file = requireNotNull(files.findByUri("sent"))
            assertEquals(id, file.bookId)
            assertEquals(OPENED_FILES_ROOT, file.rootUri)
            assertEquals("Sent Book.epub", file.displayPath)
            assertFalse(file.missing)
            assertEquals(listOf("sent"), documents.kept)
            // The same file again, as a re-delivered intent would, opens the same book.
            assertEquals(id, bookId("sent"))
            assertEquals(1, files.getAll().size)
            assertNotNull(db.bookDao().getById(id))
        }

    @Test fun knownContentOpensItsBookAndAddsALocationOnlyWhenNoneCanBeRead() =
        runBlocking {
            tree.put("R/book", root = "R", bytes = "same".toByteArray())
            addFolder("R")
            runner.run()
            val id = requireNotNull(files.findByUri("R/book")).bookId
            db.bookDao().setIgnored(id, true)
            send("sent", bytes = "same".toByteArray(), name = "Copy.epub")
            assertEquals(id, bookId("sent"))
            assertNull(files.findByUri("sent"))
            assertTrue(documents.kept.isEmpty())
            assertTrue(requireNotNull(db.bookDao().getById(id)).ignored)
            tree.failOpen += "R/book"
            assertEquals(id, bookId("sent"))
            assertEquals(id, files.findByUri("sent")?.bookId)
            assertEquals(setOf(id), files.getAll().mapTo(mutableSetOf()) { it.bookId })
        }

    @Test fun protectedFileIsListedAndLabelledButNotOpened() =
        runBlocking {
            val locked =
                TestEpubBuilder()
                    .title("Locked")
                    .encryption("http://www.w3.org/2001/04/xmlenc#aes256-cbc")
                    .build()
            send("locked", bytes = locked)
            val result = open("locked") as OpenedBookResult.Protected
            assertTrue(requireNotNull(db.bookDao().getById(result.bookId)).drmProtected)
        }

    @Test fun unreadableFileFailsWithANoticeAndStoresNothing() =
        runBlocking {
            send("gone")
            tree.failOpen += "gone"
            assertTrue(open("gone") is OpenedBookResult.Failed)
            assertTrue(files.getAll().isEmpty())
        }

    @Test fun openedLocationSurvivesRescanAndFolderRemovalThenGoesMissing() =
        runBlocking {
            tree.put("R/other", root = "R")
            addFolder("R")
            send("sent")
            val id = bookId("sent")
            access.grants += Uri.parse("sent")
            db.bookDao().update(requireNotNull(db.bookDao().getById(id)).copy(rating = 4.5))
            runner.run()
            assertFalse(requireNotNull(files.findByUri("sent")).missing)
            db.libraryFolderDao().removeForReconciliation("R")
            runner.run()
            assertTrue(requireNotNull(files.findByUri("R/other")).missing)
            assertFalse(requireNotNull(files.findByUri("sent")).missing)
            tree.failOpen += "sent"
            runner.run()
            assertTrue(requireNotNull(files.findByUri("sent")).missing)
            assertEquals(4.5, requireNotNull(db.bookDao().getById(id)).rating)
            // A missing location keeps its grant so the file can come back.
            assertTrue(Uri.parse("sent") in access.grants)
            tree.failOpen -= "sent"
            runner.run()
            assertFalse(requireNotNull(files.findByUri("sent")).missing)
        }

    @Test fun fileLaterFoundInALibraryFolderDropsItsOpenedLocation() =
        runBlocking {
            send("sent", bytes = "content".toByteArray())
            val id = bookId("sent")
            access.grants += Uri.parse("sent")
            access.grants += Uri.parse("forgotten")
            tree.put("R/book", root = "R", bytes = "content".toByteArray())
            addFolder("R")
            runner.run()
            assertNull(files.findByUri("sent"))
            assertEquals(id, files.findByUri("R/book")?.bookId)
            assertTrue(access.grants.isEmpty())
        }
}

private class SentDocuments : OpenedDocuments {
    val sent = mutableMapOf<String, OpenedDocument>()
    val kept = mutableListOf<String>()

    override fun describe(
        uri: String,
        mimeType: String?,
    ) = sent.getValue(uri).let { if (mimeType == null) it else it.copy(mimeType = mimeType) }

    override fun keepAccess(uri: String) {
        kept += uri
    }
}

private class GrantAccess : FolderAccess {
    val grants = mutableSetOf<Uri>()

    override suspend fun displayName(uri: Uri) = "Books"

    override fun hasRead(uri: Uri) = uri in grants

    override fun takeRead(uri: Uri) {
        grants += uri
    }

    override fun releaseRead(uri: Uri) {
        grants -= uri
    }

    override fun documentReads() = grants.toList()
}
