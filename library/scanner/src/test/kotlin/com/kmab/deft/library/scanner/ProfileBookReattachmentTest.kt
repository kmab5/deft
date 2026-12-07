package com.kmab.deft.library.scanner

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.common.ContentHasher
import com.kmab.deft.core.common.TimeSource
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.ContentHash
import com.kmab.deft.format.epub.EpubMetadataExtractor
import com.kmab.deft.format.epub.TestEpubBuilder
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class ProfileBookReattachmentTest {
    private val db =
        Room
            .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

    @After fun close() = db.close()

    @Test fun firstFileForProfileBookHydratesMetadataAndKeepsIdentityAndHistory() =
        runBlocking {
            val tree = FakeDocumentTree()
            val scanner =
                LibraryScanner(
                    tree,
                    ContentHasher(),
                    MetadataExtractorRegistry(setOf(EpubMetadataExtractor())),
                    object : CoverStore {
                        override suspend fun save(
                            hash: ContentHash,
                            image: ByteArray,
                        ): String = hash.hex
                    },
                    db,
                    TimeSource { Instant.EPOCH },
                )
            val epub = TestEpubBuilder().title("Embedded title").creator("Embedded writer").build()
            val entity =
                BookEntity(
                    contentHash = ContentHasher().hash(epub.inputStream()).hex,
                    format = BookFormat.EPUB,
                    title = "Imported title",
                    sortTitle = "imported title",
                    rating = 4.5,
                    ratingOverride = 4.5,
                    addedAt = Instant.EPOCH,
                )
            val id = db.bookDao().insert(entity)
            val history =
                com.kmab.deft.core.database.entity
                    .ReadThroughEntity(bookId = id, startedAt = Instant.EPOCH)
            db.trackingDao().insertReadThrough(history)
            tree.put("one", bytes = epub)
            assertEquals(1, scanner.scan(listOf("R"), setOf(BookFormat.EPUB)).reattached)
            val enriched = requireNotNull(db.bookDao().getById(id))
            assertFalse(db.bookDao().isMissing(id))
            assertEquals("Embedded title", enriched.title)
            assertEquals(listOf("Embedded writer"), db.bookDao().getAuthorNames(id))
            assertEquals(4.5, enriched.ratingOverride)
            assertEquals(1, db.trackingDao().getReadThroughs(id).size)
            assertEquals(
                id,
                db
                    .bookFileDao()
                    .getAll()
                    .single()
                    .bookId,
            )
        }
}
