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

    private fun editionSnapshot(): ExportSnapshot {
        val other =
            book.copy(
                id = 2,
                hash = "cd".repeat(32),
                format = "TXT",
                rating = 4.5,
                ratingOverride = 4.5,
                review = "other review",
                reads = listOf(ReadThrough(2, 2, now, now, ReadThroughOutcome.FINISHED, rating = 3.0)),
            )
        val category = ExportCategory("shelf", emptyList(), mapOf(1L to 1.0, 2L to 3.0, 99L to 9.0), 5.0)
        val session =
            com.kmab.deft.core.model.ReadingSession(
                "s",
                1,
                null,
                now.minusSeconds(300),
                now,
                300,
                finalized = true,
            )
        return ExportSnapshot(listOf(book, other), listOf(category), listOf(session), ZoneOffset.UTC)
    }

    @Test fun savedFilesRespectScopePrivacyAndGroupingInEveryFormat() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val data = editionSnapshot()
        val books = data.books.map { it.copy(favorite = true, title = "Edition " + it.id) }
        val excluded = book.copy(id = 99, hash = "ef".repeat(32), title = "EXCLUDED_BOOK", favorite = false)
        val library = ExportSnapshot(books + excluded, data.categories, data.sessions, data.zone)
        val selected = library.filtered(ExportFilter.Favorites)
        val group = suggestEditionGroups(data.books).single().copy(representative = 2)
        for (format in ExportFormat.entries) {
            for (grouped in listOf(false, true)) {
                val scoped = if (grouped) selected.grouped(listOf(group)) else selected
                val output = scoped.prepareFile(context, format, true, ExportPrivacy())
                try {
                    val text = output.file.readText()
                    assertTrue(text.contains("Edition 2"))
                    assertEquals(!grouped, text.contains("Edition 1"))
                    val privateText = listOf("EXCLUDED_BOOK", "reader note", "quoted words", "other review")
                    assertFalse(privateText.any(text::contains))
                    assertFalse(text.contains(context.filesDir.absolutePath))
                } finally {
                    discardExportFile(output.file)
                }
            }
        }
        assertEquals(2, data.books.size)
        assertEquals(
            3.0,
            data.byId
                .getValue(2)
                .reads
                .single()
                .rating,
        )
    }

    @Test fun editionGroupingUsesOneRepresentativeAndKeepsEveryEligibleReadingRecord() {
        val data = editionSnapshot()
        val other = data.byId.getValue(2L)
        val suggested = suggestEditionGroups(data.books).single()
        val grouped = data.grouped(listOf(suggested.copy(representative = other.id)))
        val profile = ProfileExporter(grouped).model(ExportPrivacy(), "1.0", now)
        val value = profile.getJSONArray("books").getJSONObject(0)
        assertEquals(1, profile.getJSONArray("books").length())
        assertEquals(other.hash, value.getString("contentHash"))
        assertEquals(300L, value.getLong("activeSeconds"))
        assertEquals(1, value.getJSONArray("readThroughs").length())
        assertEquals(4.5, value.getDouble("ratingOverride"), 0.0)
        assertEquals(3.0, value.getJSONArray("readThroughs").getJSONObject(0).getDouble("rating"), 0.0)
        assertFalse(profile.toString().contains("other review"))
        assertFalse(profile.toString().contains("quoted words"))
        val optIn = ProfileExporter(grouped).model(ExportPrivacy(notes = true), "1.0", now)
        assertEquals(
            2,
            optIn
                .getJSONArray("books")
                .getJSONObject(0)
                .getJSONArray("annotations")
                .length(),
        )
        assertFalse(optIn.toString().contains("quoted words"))
        assertFalse(profile.getJSONArray("categories").getJSONObject(0).has("ratingOverride"))
        assertEquals(2, grouped.noteCount)
        assertEquals(2, data.books.size)
        assertEquals(
            2,
            CatalogCsv
                .write(grouped, unmatched = true)
                .trimEnd()
                .lines()
                .size,
        )
        assertTrue(CatalogCsv.write(grouped, unmatched = true, reviews = true).contains("other review"))
        assertEquals(
            3,
            CatalogCsv
                .write(data, unmatched = true)
                .trimEnd()
                .lines()
                .size,
        )
        assertTrue(runCatching { data.grouped(listOf(suggested, suggested)) }.isFailure)
    }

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

    @Test fun editsRespectTheVisibleScopeAndKeepGroupMembershipUnique() {
        val group = EditionGrouping(listOf(EditionGroup(1, setOf(1, 2, 3)), EditionGroup(5, setOf(4, 5))))
        val visible = setOf(2L, 3L, 4L)
        val partial = group.visible(visible).single()
        assertEquals(2L, partial.representative)
        group.edit(visible, partial, EditionGroup(4, setOf(3, 4)))
        assertEquals(listOf(EditionGroup(4, setOf(1, 3, 4))), group.groups)
        group.edit(visible, group.visible(visible).single(), null)
        assertTrue(group.groups.orEmpty().isEmpty())
    }

    @Test fun suggestionsRespectConfirmedWorkIdsAndRequireIdentifyingMetadata() {
        val matched = book.copy(edition = ExportEdition("E1", "W1", null, null))
        val reprint = book.copy(id = 2, title = "  A   Book ")
        assertEquals(setOf(1L, 2L), suggestEditionGroups(listOf(matched, reprint)).single().members)
        val otherWork = book.copy(id = 3, edition = ExportEdition("E3", "W3", null, null))
        assertTrue(suggestEditionGroups(listOf(matched, reprint, otherWork)).isEmpty())
        val anonymous = book.copy(authors = emptyList())
        assertTrue(suggestEditionGroups(listOf(anonymous, anonymous.copy(id = 2))).isEmpty())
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
                        "0807008095",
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
        assertEquals(CatalogCsv.write(data).lineSequence().first(), csv.lineSequence().first())
        val imported = ReadingImportFile.parse(csv.byteInputStream()).books.single()
        assertEquals("Catalog, title", imported.title)
        assertEquals(listOf("A. Grey"), imported.authors)
        assertEquals(3.5, imported.rating)
        val hardcover = CatalogCsv.write(data, format = ExportFormat.Hardcover).trimEnd().replace("\r\n", "\n")
        val nativeTemplate = checkNotNull(javaClass.getResource("/hardcover.csv")).readText().trimEnd()
        assertEquals(nativeTemplate.replace("\r\n", "\n"), hardcover)
        assertFalse(CatalogCsv.write(data, categories = false, format = ExportFormat.StoryGraph).contains("my-shelf"))
        val local = ExportSnapshot(listOf(book.copy(localIsbn13 = "9780441172719")), emptyList(), emptyList())
        assertTrue(
            CatalogCsv.write(local, unmatched = true, format = ExportFormat.StoryGraph).contains(",9780441172719,"),
        )
    }

    @Test fun catalogsUseTheirOwnNamesAndIdentifiers() {
        val credits =
            listOf(
                ProfileCredit(
                    "A",
                    "author",
                    platformNames = mapOf("hardcover" to "Catalog A", "storygraph" to "Story A"),
                ),
                ProfileCredit("B", "author"),
                ProfileCredit("C", "translator"),
            )
        val ids =
            listOf(
                ProfileIdentifier("hardcover", "edition", "edition", "43"),
                ProfileIdentifier("hardcover", "book", "work", "42"),
                ProfileIdentifier("goodreads", "book", "edition", "44"),
                ProfileIdentifier("amazon", "asin", "edition", "B012345678"),
            )
        val record = book.copy(authors = listOf("A", "B"), credits = credits, identifiers = ids)
        val data = ExportSnapshot(listOf(record), emptyList(), emptyList(), ZoneOffset.UTC)
        val hardcover = CatalogCsv.write(data, format = ExportFormat.Hardcover)
        val imported = ReadingImportFile.parse(hardcover.byteInputStream()).books.single()
        assertEquals(listOf("Catalog A, B"), imported.authors)
        assertEquals(ids.filter { it.provider != "goodreads" }.toSet(), imported.identifiers.toSet())
        val story = CatalogCsv.write(data, format = ExportFormat.StoryGraph)
        assertTrue(story.contains(",Story A,,B,"))
        val goodreads = CatalogCsv.write(data)
        assertTrue(
            goodreads
                .lineSequence()
                .drop(1)
                .first()
                .startsWith("44,"),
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
        assertTrue(csv.contains(",2026/12/02,2026/12/02,"))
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
