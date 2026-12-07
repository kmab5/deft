package com.kmab.deft.library.scanner

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.kmab.deft.core.common.ContentHasher
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.database.entity.BookFileEntity
import com.kmab.deft.core.database.model.BookDetails
import com.kmab.deft.core.datastore.ConversionSettingsRepository
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.format.convert.TxtConverter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BookPreparationTest {
    @get:Rule val temp = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tree = FakeDocumentTree()
    private val original = "This is the library book.".toByteArray()

    @After fun close() = scope.cancel()

    @Test fun preparedCopyRequiresAnAccessibleMatchingOriginalAndCanUseADuplicate() =
        runBlocking {
            val cache = ConversionCache(temp.newFolder())
            val settings =
                ConversionSettingsRepository(
                    PreferenceDataStoreFactory.create(scope = scope) { temp.root.resolve("settings.preferences_pb") },
                )
            val preparation = BookPreparation(MetadataExtractorRegistry(setOf(TxtConverter)), cache, tree, settings)
            tree.put("source", bytes = original)
            val book = book()
            val initial = preparation.acquire(book).use { it.file.readBytes() }
            val adjusted = book.copy(book = book.book.copy(readerPrefsJson = """{"txt":{"joinWrappedLines":true}}"""))
            preparation.acquire(book).use { default ->
                preparation.acquire(adjusted).use { joined ->
                    org.junit.Assert.assertNotEquals(default.version, joined.version)
                    org.junit.Assert.assertNotEquals(default.file, joined.file)
                    assertArrayEquals(initial, default.file.readBytes())
                }
            }
            tree.failOpen.add("source")
            assertThrows(IOException::class.java) { runBlocking { preparation.acquire(book) } }
            tree.failOpen.clear()
            tree.put("source", bytes = "A different book.".toByteArray(), stamp = 2)
            assertThrows(IOException::class.java) { runBlocking { preparation.acquire(book) } }
            cache.clear()
            assertThrows(IOException::class.java) { runBlocking { preparation.acquire(book) } }
            assertEquals(0L, cache.sizeBytes())
            tree.put("copy", bytes = original)
            val copies = book.copy(files = book.files + book.files.single().copy(uri = "copy"))
            preparation.acquire(copies).use { assertArrayEquals(initial, it.file.readBytes()) }
            var reads = 0
            tree.onRead = { reads++ }
            preparation.acquire(book.copy(files = copies.files.takeLast(1))).close()
            assertEquals(0, reads)
        }

    private fun book(): BookDetails {
        val book =
            BookEntity(
                id = 1,
                contentHash = ContentHasher().hash(original.inputStream()).hex,
                format = BookFormat.TXT,
                title = "Book",
                sortTitle = "book",
                addedAt = Instant.EPOCH,
            )
        val file =
            BookFileEntity(
                bookId = book.id,
                rootUri = "R",
                uri = "source",
                displayPath = "Books/Book.txt",
                size = original.size.toLong(),
                lastModified = 1,
                missing = false,
                lastSeenAt = Instant.EPOCH,
            )
        return BookDetails(book, "", listOf(file))
    }
}
