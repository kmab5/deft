package com.kmab.deft.library.scanner

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.common.ContentHasher
import com.kmab.deft.core.common.TimeSource
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.ReaderPreferences
import com.kmab.deft.core.model.TxtOptions
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TextImportDefaultsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val tree = FakeDocumentTree()
    private val scanner =
        LibraryScanner(
            tree,
            ContentHasher(),
            MetadataExtractorRegistry(emptySet()),
            FileCoverStore(context.filesDir),
            db,
            TimeSource { Instant.EPOCH },
            txtDefaults = { TxtOptions("windows-1251", true) },
        )

    @After fun close() = db.close()

    @Test fun newTextBooksKeepTheirImportOptionsAndIndependentOpeningMode() =
        runBlocking {
            tree.put("text", bytes = "Hello".toByteArray())
            val (entry, bytes) = tree.files.getValue("text")
            tree.files["text"] = entry.copy(name = "sample.txt") to bytes
            scanner.scan(listOf("R"), setOf(BookFormat.TXT))
            val id =
                db
                    .bookFileDao()
                    .getAll()
                    .single()
                    .bookId
            val repository = BookRepository(db)
            val defaults =
                ReaderPreferences(reflowDefaults = mapOf(BookFormat.TXT to true))
            assertEquals(true, repository.openingScroll(id, defaults))
            repository.recordOpened(id)
            assertEquals(true, repository.openingScroll(id, ReaderPreferences()))
            repository.setBookScroll(id, false)
            assertEquals(false, repository.openingScroll(id, defaults))
            val book = requireNotNull(repository.getBook(id)).book
            assertEquals(
                TxtOptions("windows-1251", true),
                TxtOptions.fromJson(book.readerPrefsJson),
            )
        }
}
