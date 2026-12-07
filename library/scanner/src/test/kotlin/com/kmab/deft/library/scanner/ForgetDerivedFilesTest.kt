package com.kmab.deft.library.scanner

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.database.entity.CategoryEntity
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.ContentHash
import kotlinx.coroutines.runBlocking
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
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ForgetDerivedFilesTest {
    @get:Rule val temp = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private val hash = ContentHash("a".repeat(64))
    private val otherHash = ContentHash("b".repeat(64))
    private val now = Instant.parse("2026-11-18T12:00:00Z")
    private lateinit var covers: File
    private lateinit var cache: ConversionCache
    private lateinit var repository: BookRepository

    @Before fun open() {
        covers = temp.newFolder("covers")
        cache = ConversionCache(temp.newFolder("converted-books"))
        repository = repository(cache)
    }

    @After fun close() = db.close()

    @Test fun forgetRemovesTheBooksCoversAndConvertedEditionsButNothingElse() =
        runBlocking {
            val cover = cover("${hash.hex}.jpg")
            val override = cover("matched-00000000-0000-0000-0000-000000000001.jpg")
            val otherCover = cover("${otherHash.hex}.jpg")
            val source = temp.newFile("original.mobi").apply { writeText("Original bytes") }
            val id = addBook(hash, cover.absolutePath, override.absolutePath)
            val other = addBook(otherHash, otherCover.absolutePath)
            val editions =
                listOf(PreparedEdition(hash, 1), PreparedEdition(hash, 2, "utf8"), PreparedEdition(otherHash, 1))
                    .map { edition -> cache.acquire(edition, { 1000 }) { it.writeText("ebook") }.also { it.close() } }
                    .map { it.file }
            repository.forget(id)
            assertNull(repository.getBook(id))
            assertFalse(cover.exists())
            assertFalse(override.exists())
            assertEquals(listOf(false, false, true), editions.map { it.exists() })
            assertTrue(otherCover.exists())
            assertEquals(other, repository.getBook(other)?.book?.id)
            assertEquals("Original bytes", source.readText())
        }

    @Test fun forgetKeepsCoversStillShownElsewhereAndFilesOutsideThePrivateFolder() =
        runBlocking {
            val shared = cover("matched-00000000-0000-0000-0000-000000000002.jpg")
            val categoryCover = cover("${hash.hex}.jpg")
            val outside = temp.newFile("outside.jpg").apply { writeText("not Deft's") }
            val escaping = File(covers, "../outside.jpg")
            val id = addBook(hash, categoryCover.absolutePath, shared.absolutePath)
            val escapingId = addBook(ContentHash("c".repeat(64)), escaping.path, outside.absolutePath)
            addBook(otherHash, override = shared.absolutePath)
            db.organizationDao().insertCategory(
                CategoryEntity(name = "Shelf", coverPath = categoryCover.absolutePath, createdAt = now),
            )
            repository.forget(id)
            repository.forget(escapingId)
            assertNull(repository.getBook(id))
            assertNull(repository.getBook(escapingId))
            assertTrue(shared.exists())
            assertTrue(categoryCover.exists())
            assertEquals("not Deft's", outside.readText())
        }

    @Test fun editionStillOpenInTheReaderIsRemovedWhenItsLeaseCloses() =
        runBlocking {
            val id = addBook(hash)
            val lease = cache.acquire(PreparedEdition(hash, 1), { 1000 }) { it.writeText("open book") }
            repository.forget(id)
            assertNull(repository.getBook(id))
            assertEquals("open book", lease.file.readText())
            lease.close()
            assertFalse(lease.file.exists())
        }

    @Test fun failedCleanupStillForgetsTheBook() =
        runBlocking {
            val cover = cover("${hash.hex}.jpg")
            val unusable = repository(ConversionCache(temp.newFile("not-a-folder")))
            val id = addBook(hash, cover.absolutePath)
            val unhashed = addBook(null)
            unusable.forget(id)
            unusable.forget(unhashed)
            unusable.forget(id)
            assertNull(unusable.getBook(id))
            assertNull(unusable.getBook(unhashed))
            assertFalse(cover.exists())
        }

    private fun repository(cache: ConversionCache) =
        BookRepository(db, derivedFiles = PrivateDerivedBookFiles(db, covers, cache))

    private fun cover(name: String) = File(covers, name).apply { writeText("cover") }

    private suspend fun addBook(
        hash: ContentHash?,
        cover: String? = null,
        override: String? = null,
    ): Long =
        db.bookDao().insert(
            BookEntity(
                contentHash = hash?.hex ?: "legacy",
                format = BookFormat.MOBI,
                title = "Book",
                sortTitle = "book",
                coverPath = cover,
                coverOverridePath = override,
                addedAt = now,
            ),
        )
}
