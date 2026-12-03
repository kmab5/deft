package com.kmab.deft.data.exchange

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.model.ReadThrough
import com.kmab.deft.core.model.ReadThroughOutcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class ExportContractTest {
    private val now = Instant.parse("2026-12-02T12:00:00Z")
    private val book =
        ExportBook(
            id = 1,
            hash = "ab".repeat(32),
            title = "A, Book",
            authors = listOf("Ada Grey"),
            format = "PDF",
            rating = 3.5,
            addedAt = now,
            review = "private review",
            marks = listOf(ExportMark("reader note", "quoted words", "Chapter one", 5)),
        )
    private val snapshot = ExportSnapshot(listOf(book), emptyList(), emptyList(), zone = ZoneOffset.UTC)

    @Test fun profileRequiresSeparatePermissionForEachKindOfPrivateText() {
        val exporter = ProfileExporter(snapshot)
        val safe = exporter.model(ExportPrivacy(), "0.7.0", now)
        val expected = checkNotNull(javaClass.getResource("/profile-v1.json")).readText().trim()
        assertEquals(expected, safe.toString(2))
        val notes = exporter.model(ExportPrivacy(notes = true), "0.7.0", now)
        val mark =
            notes
                .getJSONArray("books")
                .getJSONObject(0)
                .getJSONArray("annotations")
                .getJSONObject(0)
        assertEquals("reader note", mark.getString("note"))
        assertEquals(5, mark.getInt("page"))
        assertFalse(notes.toString().contains("quoted words"))
        assertFalse(notes.toString().contains("private review"))
    }

    @Test fun optingInToQuotesAndReviewsKeepsNotesPrivate() {
        val privacy = ExportPrivacy(reviews = true, quotes = true)
        val value = ProfileExporter(snapshot).model(privacy, "test", now).getJSONArray("books").getJSONObject(0)
        assertEquals("private review", value.getString("review"))
        val mark = value.getJSONArray("annotations").getJSONObject(0)
        assertEquals("quoted words", mark.getString("quote"))
        assertFalse(mark.has("note"))
    }

    @Test fun csvPreservesIsbnAndLatestCompletedReadWhenAnotherReadIsAbandoned() {
        val finished = ReadThrough(1, 1, now, now, ReadThroughOutcome.FINISHED)
        val matched =
            book.copy(
                edition = ExportEdition("OL1M", "OL1W", "0123456789", null),
                reads =
                    listOf(
                        finished,
                        finished.copy(id = 2),
                        finished.copy(id = 3, outcome = ReadThroughOutcome.ABANDONED),
                    ),
                review = "She wrote, \"Hello!\"",
            )
        val category = ExportCategory("Book Club", emptyList(), mapOf(1L to 2.5), null)
        val csv = CatalogCsv.write(ExportSnapshot(listOf(matched), listOf(category), emptyList()), reviews = true)
        assertTrue(csv.contains(",0123456789,,4,"))
        assertTrue(csv.contains("2026/12/02,2026/12/02,book-club,,did-not-finish,"))
        assertTrue(csv.contains("\"She wrote, \"\"Hello!\"\"\",,,2,"))
    }

    @Test fun csvRequiresExplicitUnmatchedOptInAndFollowsGoldenHeaderAndRow() {
        assertEquals(
            1,
            CatalogCsv
                .write(snapshot)
                .trim()
                .lines()
                .size,
        )
        val expected = checkNotNull(javaClass.getResource("/goodreads.csv")).readText().trimEnd()
        assertEquals(
            expected.replace("\r\n", "\n"),
            CatalogCsv.write(snapshot, unmatched = true).trimEnd().replace("\r\n", "\n"),
        )
    }

    @Test fun platformCsvFilesUseTheirOwnHeadersAndConfirmedEdition() {
        val matched =
            book.copy(
                edition =
                    ExportEdition(
                        "OL1M",
                        "OL1W",
                        "0123456789",
                        "9780807008096",
                        "Catalog, title",
                        listOf("A. Grey"),
                    ),
                reads = listOf(ReadThrough(1, 1, now.minusSeconds(86400), now, ReadThroughOutcome.FINISHED)),
                localIsbn13 = "9780441172719",
            )
        val category = ExportCategory("My shelf", emptyList(), mapOf(1L to 0.0), null)
        val data = ExportSnapshot(listOf(matched), listOf(category), emptyList(), ZoneOffset.UTC)
        val csv = CatalogCsv.write(data, format = ExportFormat.StoryGraph)
        val actual = csv.trimEnd().replace("\r\n", "\n")
        val expected =
            checkNotNull(
                javaClass.getResource("/storygraph.csv"),
            ).readText().trimEnd().replace("\r\n", "\n")
        assertEquals(expected, actual)
        val hardcover = CatalogCsv.write(data, format = ExportFormat.Hardcover).trimEnd().replace("\r\n", "\n")
        val nativeTemplate = checkNotNull(javaClass.getResource("/hardcover.csv")).readText().trimEnd()
        assertEquals(nativeTemplate.replace("\r\n", "\n"), hardcover)
        assertFalse(CatalogCsv.write(data, categories = false, format = ExportFormat.StoryGraph).contains("my-shelf"))
        val local = ExportSnapshot(listOf(book.copy(localIsbn13 = "9780441172719")), emptyList(), emptyList())
        assertTrue(
            CatalogCsv.write(local, unmatched = true, format = ExportFormat.StoryGraph).contains(",9780441172719,"),
        )
    }

    @Test fun hardcoverUsesTheNativeUnreadStatus() {
        val data = ExportSnapshot(listOf(book.copy(reads = emptyList())), emptyList(), emptyList())
        val csv = CatalogCsv.write(data, unmatched = true, format = ExportFormat.Hardcover)
        assertTrue(csv.contains(",Want To Read,Private,"))
    }

    @Test fun hardcoverRetainsTheStartOfAnUnfinishedReread() {
        val completed = ReadThrough(1, 1, now.minusSeconds(86400), now, ReadThroughOutcome.FINISHED)
        val current = ReadThrough(2, 1, now.plusSeconds(86400), null, ReadThroughOutcome.IN_PROGRESS)
        val data =
            ExportSnapshot(
                listOf(book.copy(reads = listOf(current, completed))),
                emptyList(),
                emptyList(),
                ZoneOffset.UTC,
            )
        val csv = CatalogCsv.write(data, unmatched = true, format = ExportFormat.Hardcover)
        assertTrue(csv.contains(",Currently Reading,Private,"))
        assertTrue(csv.contains("""2026-12-02,"2026-12-01, 2026-12-03",2026-12-02,3.5,"""))
    }

    @Test fun storyGraphReadDatesUseTheRecordedOffsetWhenExportingAfterTravel() {
        val read =
            ReadThrough(
                1,
                1,
                Instant.parse("2026-12-02T23:55:00Z"),
                Instant.parse("2026-12-03T00:05:00Z"),
                ReadThroughOutcome.FINISHED,
                endZoneOffsetSeconds = ZoneOffset.ofHours(-8).totalSeconds,
            )
        val data =
            ExportSnapshot(
                listOf(book.copy(reads = listOf(read))),
                emptyList(),
                emptyList(),
                ZoneOffset.ofHours(9),
            )
        val csv = CatalogCsv.write(data, unmatched = true, format = ExportFormat.StoryGraph)
        assertTrue(csv.contains(",02/12/2026,2026/12/02-2026/12/02,1,"))
    }

    @Test fun cancelledPickerAndFailedShareDiscardOnlyTheirOwnPrivateFiles() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()

            fun prepare() = snapshot.prepareFile(context, ExportFormat.Profile, false, ExportPrivacy(notes = true))
            val accepted = prepare()
            val cancelled = prepare()
            val failed = prepare()
            try {
                finishExportSave(context, cancelled.file, null, null)
                assertFalse(cancelled.file.exists())
                val result = runCatching { deliverExport({ failed }) { error("No share target") } }
                assertTrue(result.isFailure)
                assertFalse(failed.file.exists())
                assertTrue(accepted.file.exists())
            } finally {
                discardExportFile(accepted.file)
            }
        }

    @Test fun favoriteFilterAndOptionalIdentifiersAndCategoriesApplyToTheWholeProfile() {
        val edition = ExportEdition("OL1M", null, null, null)
        val favorite = book.copy(favorite = true, edition = edition)
        val other = book.copy(id = 2, hash = "cd".repeat(32))
        val category = ExportCategory("My shelf", emptyList(), mapOf(1L to 0.0, 2L to 1.0), 4.0)
        val data = ExportSnapshot(listOf(favorite, other), listOf(category), emptyList())
        val filtered = data.filtered(ExportFilter.Favorites)
        assertEquals(listOf(favorite), filtered.books)
        assertTrue(data.filtered(ExportFilter.Finished).books.isEmpty())
        val model = ProfileExporter(filtered).model(ExportPrivacy(categories = false, editionIds = false), "test", now)
        assertEquals(0, model.getJSONArray("categories").length())
        assertFalse(model.getJSONArray("books").getJSONObject(0).has("editionMatch"))
        assertEquals(1, model.getJSONObject("stats").getInt("books"))
        assertFalse(model.toString().contains(other.hash))
    }
}
