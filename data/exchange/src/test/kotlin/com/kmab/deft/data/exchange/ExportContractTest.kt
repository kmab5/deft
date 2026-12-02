package com.kmab.deft.data.exchange

import com.kmab.deft.core.model.ReadThrough
import com.kmab.deft.core.model.ReadThroughOutcome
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
        val csv = GoodreadsCsv.write(ExportSnapshot(listOf(matched), listOf(category), emptyList()), reviews = true)
        assertTrue(csv.contains(",0123456789,,4,"))
        assertTrue(csv.contains("2026/12/02,2026/12/02,book-club,,did-not-finish,"))
        assertTrue(csv.contains("\"She wrote, \"\"Hello!\"\"\",,,2,"))
    }

    @Test fun csvRequiresExplicitUnmatchedOptInAndFollowsGoldenHeaderAndRow() {
        assertEquals(
            1,
            GoodreadsCsv
                .write(snapshot)
                .trim()
                .lines()
                .size,
        )
        val expected = checkNotNull(javaClass.getResource("/goodreads.csv")).readText().trimEnd()
        assertEquals(
            expected.replace("\r\n", "\n"),
            GoodreadsCsv.write(snapshot, unmatched = true).trimEnd().replace("\r\n", "\n"),
        )
    }
}
