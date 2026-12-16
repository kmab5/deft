package com.kmab.deft.library.scanner

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.common.ContentHasher
import com.kmab.deft.core.common.TimeSource
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.BookSort
import com.kmab.deft.core.model.ContentHash
import com.kmab.deft.format.epub.EpubMetadataExtractor
import kotlinx.coroutines.flow.first
import org.junit.After
import java.time.Instant

abstract class ScannerFixture {
    protected val db =
        Room
            .inMemoryDatabaseBuilder(
                ApplicationProvider.getApplicationContext(),
                AppDatabase::class.java,
            ).allowMainThreadQueries()
            .build()
    protected val tree = FakeDocumentTree()
    protected var covers = 0
    protected val scanner =
        LibraryScanner(
            tree,
            ContentHasher(),
            MetadataExtractorRegistry(setOf(EpubMetadataExtractor())),
            object : CoverStore {
                override suspend fun save(
                    hash: ContentHash,
                    image: ByteArray,
                ): String {
                    covers++
                    return "private/${hash.hex}.jpg"
                }
            },
            db,
            TimeSource { Instant.EPOCH },
        )

    protected suspend fun scan(
        roots: List<String> = listOf("R"),
        removed: List<String> = emptyList(),
    ) = scanner.scan(roots, setOf(BookFormat.EPUB), removed)

    protected suspend fun books(missing: Boolean = true) =
        BookRepository(db).observeBooks(missing, emptySet(), BookSort.TITLE).first()

    @After fun close() = db.close()
}
