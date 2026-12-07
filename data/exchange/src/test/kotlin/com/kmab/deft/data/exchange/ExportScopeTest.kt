package com.kmab.deft.data.exchange

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.database.entity.CategoryEntity
import com.kmab.deft.core.database.entity.CategoryMemberEntity
import com.kmab.deft.core.database.entity.HighlightEntity
import com.kmab.deft.core.database.entity.ReadingSessionEntity
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.HighlightColor
import com.kmab.deft.core.model.TrackingPreferences
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class ExportScopeTest {
    private lateinit var db: AppDatabase
    private val now = Instant.parse("2026-12-02T12:00:00Z")

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()
    }

    @After fun close() = db.close()

    @Test fun missingAndUnsupportedBooksKeepSeparateHistoriesAndScopedStreaks() =
        runBlocking {
            val first = book("a", 3.0, format = BookFormat.MOBI)
            val second = book("b", 5.0)
            val ignored = book("c", 1.0, ignored = true)
            val category =
                db.organizationDao().insertCategory(
                    CategoryEntity(name = "Shared", createdAt = now, ratingOverride = 2.0),
                )
            db.organizationDao().putMembers(
                listOf(first, second, ignored).mapIndexed { index, id ->
                    CategoryMemberEntity(category, id, index + 0.5, false, now)
                },
            )
            listOf(first, second).forEach { id ->
                db.openHelper.writableDatabase.execSQL(
                    "INSERT INTO edition_matches (bookId,editionId,workId,canonicalTitle,canonicalAuthors) " +
                        "VALUES (?, 'OL1M','OL1W','Same','[]')",
                    arrayOf(id),
                )
            }
            session(first, now.minusSeconds(86400))
            session(second, now)
            addNote(first)
            val repo = ExportRepository(db) { TrackingPreferences() }
            val all = repo.snapshot(null)
            val full = ProfileExporter(all).model(ExportPrivacy(), "test", now)
            assertEquals(2, full.getJSONArray("books").length())
            assertEquals(2, full.getJSONObject("stats").getInt("longestStreakDays"))
            assertEquals(2.0, full.getJSONArray("categories").getJSONObject(0).getDouble("ratingOverride"), 0.0)
            val subset =
                ProfileExporter(
                    repo.snapshot(setOf(first, ignored)),
                ).model(ExportPrivacy(notes = true), "test", now)
            val onlyBook = subset.getJSONArray("books").getJSONObject(0)
            assertEquals("a".repeat(64), onlyBook.getString("contentHash"))
            assertEquals("MOBI", onlyBook.getString("format"))
            assertEquals(3.0, onlyBook.getDouble("rating"), 0.0)
            assertEquals(120, onlyBook.getInt("activeSeconds"))
            assertEquals("OL1M", onlyBook.getJSONObject("editionMatch").getString("editionId"))
            val mark = onlyBook.getJSONArray("annotations").getJSONObject(0)
            assertEquals("my words", mark.getString("note"))
            assertEquals("Chapter 1", mark.getString("chapter"))
            assertFalse(subset.toString().contains("private context"))
            assertFalse(subset.toString().contains("secret"))
            assertFalse(subset.toString().contains("passage"))
            assertEquals(1, subset.getJSONObject("stats").getInt("longestStreakDays"))
            assertEquals(120, subset.getJSONObject("stats").getInt("activeSeconds"))
            val scopedCategory = subset.getJSONArray("categories").getJSONObject(0)
            assertEquals(3.0, scopedCategory.getDouble("averageRating"), 0.0)
            assertFalse(scopedCategory.has("ratingOverride"))
            assertEquals(1, scopedCategory.getJSONArray("members").length())
        }

    @Test fun epubPositionSuppliesPageContextOnlyWhenAnExplicitPageIsAbsent() =
        runBlocking {
            val epub = book("a", 3.0, format = BookFormat.EPUB)
            val pdf = book("b", 4.0, format = BookFormat.PDF)
            addNote(epub, """{"locations":{"position":23}}""")
            addNote(epub, """{"locations":{"position":23,"page":7}}""")
            addNote(pdf, """{"locations":{"position":86}}""")
            val snapshot = ExportRepository(db) { TrackingPreferences() }.snapshot(null)
            val epubMarks = snapshot.byId.getValue(epub).marks
            val pdfMarks = snapshot.byId.getValue(pdf).marks
            assertEquals(listOf(23, 7), epubMarks.map { it.page })
            assertEquals(null, pdfMarks.single().page)
        }

    @Test fun pageNoteExportsPointOnlyWithNotesAndNeverCountsPageLabelAsAQuote() =
        runBlocking {
            val id = book("a", 4.0, format = BookFormat.PDF)
            db.bookDao().saveReaderPreferences(
                id,
                """{"continuous":true,"fit":"WIDTH","inverted":true,"crop":true,"rtl":false}""",
            )
            addNote(
                id,
                """{"href":"page/3","locations":{"page":3,"x":0.125,"y":0.875},"noteId":"private-id"}""",
                HighlightColor.GREEN,
            )
            val snapshot = ExportRepository(db) { TrackingPreferences() }.snapshot(null)
            val exporter = ProfileExporter(snapshot)
            assertEquals(0, snapshot.quoteCount)
            val quotesOnly = exporter.model(ExportPrivacy(quotes = true), "test", now).toString()
            assertFalse(quotesOnly.contains("my words"))
            assertFalse(quotesOnly.contains("point"))
            val result = exporter.model(ExportPrivacy(notes = true), "test", now).getJSONArray("books").getJSONObject(0)
            val fixedLayout = result.getJSONObject("fixedLayout")
            assertEquals("WIDTH", fixedLayout.getString("fit"))
            assertFalse(fixedLayout.getBoolean("horizontal"))
            assertTrue(fixedLayout.getBoolean("animateScroll"))
            val mark = result.getJSONArray("annotations").getJSONObject(0)
            assertEquals(3, mark.getInt("page"))
            assertEquals(0.875, mark.getJSONObject("point").getDouble("y"), 0.0)
            assertEquals("GREEN", mark.getString("pinColor"))
            assertFalse(quotesOnly.contains("pinColor"))
            assertFalse(mark.has("quote"))
            assertFalse(mark.toString().contains("private-id"))
        }

    private suspend fun addNote(
        book: Long,
        locator: String = """{"href":"file:///secret/path","title":"Chapter 1","text":{"before":"private context"}}""",
        color: HighlightColor = HighlightColor.NONE,
    ) {
        db.highlightDao().insert(
            HighlightEntity(
                bookId = book,
                locator = locator,
                text = "passage",
                color = color,
                note = "my words",
                totalProgression = 0.0,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    private suspend fun book(
        key: String,
        rating: Double,
        ignored: Boolean = false,
        format: BookFormat = BookFormat.DJVU,
    ): Long =
        db.bookDao().insert(
            BookEntity(
                contentHash = key.repeat(64),
                format = format,
                title = key,
                sortTitle = key,
                addedAt = now,
                rating = rating,
                ignored = ignored,
            ),
        )

    private suspend fun session(
        book: Long,
        at: Instant,
    ) = db.trackingDao().upsertSession(
        ReadingSessionEntity(
            "$book-$at",
            book,
            null,
            at,
            at.plusSeconds(120),
            120,
            null,
            null,
            0.0,
            0.0,
            0,
            null,
            null,
            false,
            0,
            true,
            minimumSessionSeconds = 30,
        ),
    )
}
