package com.kmab.deft.data.exchange

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.database.entity.CategoryEntity
import com.kmab.deft.core.database.entity.CategoryMemberEntity
import com.kmab.deft.core.database.entity.ReadThroughEntity
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.ReadThroughOutcome
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class ReadingImportIntegrationTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: ReadingImportRepository

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()
        repo = ReadingImportRepository(db)
    }

    @After fun close() = db.close()

    @Test fun partialCategoriesMatchExistingBooksAndPreserveUnselectedData() =
        runBlocking {
            val first = add("a", 4.5)
            val second = add("b")
            val a = "a".repeat(64)
            val b = "b".repeat(64)
            val categories =
                """[{"name":"Shelf","members":[{"contentHash":"$b"},{"contentHash":"$a"}]},
                    {"name":"Later","types":["Reading list"],"ratingOverride":4}]"""
            val partial = """{"schemaVersion":1,"categories":$categories}"""
            val preview = repo.preview(ReadingImportFile.parse(partial.byteInputStream()))
            assertEquals(2, preview.defaults.size)
            repo.apply(preview, preview.defaults)
            val dao = db.organizationDao()
            assertEquals(setOf("Shelf", "Later"), dao.categories().map { it.name }.toSet())
            assertEquals(4.0, dao.categories().single { it.name == "Later" }.ratingOverride)
            assertEquals("Reading list", dao.type(dao.typeLinks().single().typeId)?.name)
            assertEquals(listOf(second, first), dao.members().sortedBy { it.position }.map { it.bookId })
            val update =
                """{"schemaVersion":1,"books":[{"contentHash":"$a","rating":1,"favorite":true}],
                    "categories":[{"name":"Shelf","members":[{"contentHash":"$a","position":0}]}]}"""
            repeat(2) {
                val next = repo.preview(ReadingImportFile.parse(update.byteInputStream()))
                repo.apply(next, mapOf(0 to ImportDecision(first)), setOf(ImportField.CATEGORIES), fileOrder = true)
            }
            assertEquals(listOf(first, second), dao.members().sortedBy { it.position }.map { it.bookId })
            assertEquals(4.5, db.bookDao().getById(first)?.rating)
            assertEquals(false, db.bookDao().getById(first)?.favorite)
            assertTrue(db.trackingDao().getReadThroughs(first).isEmpty())
        }

    @Test fun exactImportMergesOnceAndPreservesLocalReadingAndAssessmentByDefault() =
        runBlocking {
            val id = add("a", 4.5)
            db.trackingDao().insertReadThrough(
                ReadThroughEntity(bookId = id, startedAt = Instant.parse("2026-12-03T12:00:00Z")),
            )
            val file = fixture("hardcover.csv")
            repeat(2) {
                val preview = repo.preview(file)
                assertEquals(ImportDecision(id), preview.defaults[0])
                repo.apply(preview, preview.defaults)
            }
            val reads = db.trackingDao().getReadThroughs(id)
            assertEquals(listOf(ReadThroughOutcome.IN_PROGRESS, ReadThroughOutcome.FINISHED), reads.map { it.outcome })
            assertEquals(4.5, db.bookDao().getById(id)?.rating)
            assertEquals(1, db.organizationDao().members().size)
            assertTrue(db.trackingDao().getSessions(id).isEmpty())
            val preview = repo.preview(file)
            repo.apply(preview, mapOf(0 to ImportDecision(id, useIncoming = true)))
            assertEquals(3.5, db.bookDao().getById(id)?.ratingOverride)
            assertEquals(2, db.trackingDao().getReadThroughs(id).size)
        }

    @Test fun repeatedLocalCategoryNamesSkipOnlyThatMembershipAndAreReported() =
        runBlocking {
            val id = add("a")
            val dao = db.organizationDao()
            val shelves = List(2) { dao.insertCategory(CategoryEntity(name = "my-shelf", createdAt = Instant.EPOCH)) }
            val file = fixture("hardcover.csv")
            repeat(2) {
                val preview = repo.preview(file)
                val result = repo.apply(preview, preview.defaults)
                assertEquals(1, result.imported)
                assertEquals("category · my-shelf", result.skipped.single().label)
                assertEquals(
                    "Several local categories share this name, so 1 book could not be added.",
                    result.skipped.single().reason,
                )
            }
            assertEquals(3.5, db.bookDao().getById(id)?.ratingOverride)
            assertEquals(1, db.trackingDao().getReadThroughs(id).size)
            assertEquals(
                shelves,
                dao
                    .categories()
                    .filter { it.name == "my-shelf" }
                    .map { it.id }
                    .sorted(),
            )
            assertTrue(dao.members().isEmpty())
            dao.putMembers(listOf(CategoryMemberEntity(shelves.last(), id, 1.0, false, Instant.EPOCH)))
            val preview = repo.preview(file)
            assertTrue(repo.apply(preview, preview.defaults).skipped.isEmpty())
            assertEquals(1, dao.members().size)
        }

    @Test fun unreadableRowsAreCountedInTheResultWhileTheOtherRowsApply() =
        runBlocking {
            val id = add("a")
            val csv =
                "Title,Author,Exclusive Shelf,My Rating,ISBN13\r\n" +
                    "\"Catalog, title\",A. Grey,read,4,9780807008096\r\n" +
                    "Other,B,mystery-shelf,3,"
            val preview = repo.preview(ReadingImportFile.parse(csv.byteInputStream()))
            assertEquals(1, preview.rows.size)
            val result = repo.apply(preview, preview.defaults)
            assertEquals(1, result.imported)
            val unread = ImportIssue("row 3", "Other", "Unknown reading status: mystery-shelf.")
            assertEquals(listOf(unread), result.skipped)
            assertEquals(
                "Imported reading data for 1 book. Skipped 1 item that could not be read or applied.",
                result.summary,
            )
            assertEquals(4.0, db.bookDao().getById(id)?.ratingOverride)
        }

    @Test fun ambiguousEditionAndTitleSuggestionsWaitForExplicitChoiceAndMissingBooksAreSkipped() =
        runBlocking {
            val a = add("a")
            val b = add("b")
            val file = fixture("hardcover.csv")
            val preview = repo.preview(file)
            assertTrue(preview.defaults.isEmpty())
            assertEquals(
                setOf(a, b),
                preview.rows
                    .single()
                    .candidates
                    .map { it.id }
                    .toSet(),
            )
            repo.apply(preview, mapOf(0 to ImportDecision(b)))
            assertNull(db.bookDao().getById(a)?.rating)
            val unmatched = repo.preview(fixture("profile-v1.json"))
            assertTrue(unmatched.defaults.isEmpty())
            assertTrue(
                unmatched.rows
                    .single()
                    .candidates
                    .isEmpty(),
            )
            val suggest = repo.preview(file.copy(books = listOf(file.books.single().copy(isbns = emptySet()))))
            assertTrue(suggest.defaults.isEmpty())
            assertEquals(
                2,
                suggest.rows
                    .single()
                    .candidates.size,
            )
        }

    @Test fun filelessProfileBooksRequireOptInAndBecomeExactMatches() =
        runBlocking {
            val file = fixture("profile-v1.json")
            val book =
                file.books.single().copy(
                    attempts = listOf(ImportedAttempt(Instant.EPOCH, Instant.EPOCH, ReadThroughOutcome.FINISHED)),
                )
            val preview = repo.preview(file.copy(books = listOf(book)))
            assertTrue(preview.defaults.isEmpty())
            assertTrue(preview.rows.single().canCreate)
            assertTrue(db.importLibrary().isEmpty())
            val create = mapOf(0 to ImportDecision(id = null))
            repo.apply(preview, create)
            val added = db.importLibrary().single()
            assertEquals(book.hash, added.hash)
            assertEquals("Ada Grey", added.authors)
            assertEquals("PDF", added.format)
            assertEquals(3.5, added.rating)
            assertTrue(db.bookDao().isMissing(added.id))
            assertEquals(ReadThroughOutcome.FINISHED, added.reads.single().outcome)
            val again = repo.preview(preview.file)
            assertEquals(ImportDecision(added.id), again.defaults[0])
            assertTrue(!again.rows.single().canCreate)
            repo.apply(again, again.defaults)
            assertEquals(
                1,
                db
                    .importLibrary()
                    .single()
                    .reads.size,
            )
            val csv = repo.preview(fixture("hardcover.csv"))
            assertTrue(!csv.rows.single().canCreate)
            assertTrue(runCatching { repo.apply(csv, create) }.isFailure)
        }

    @Test fun staleSecondChoiceRollsBackFirstAndDiscardedOrCancelledPreviewDoesNotWrite() =
        runBlocking {
            val a = add("a")
            val b = add("b")
            val source = fixture("profile-v1.json")
            val file = source.copy(books = listOf("a", "b").map { source.books.single().copy(hash = it.repeat(64)) })
            val preview = repo.preview(file)
            assertNull(db.bookDao().getById(a)?.rating)
            val pending =
                launch(start = kotlinx.coroutines.CoroutineStart.LAZY) { repo.apply(preview, preview.defaults) }
            pending.cancelAndJoin()
            db.bookDao().setIgnored(b, true)
            val error = runCatching { repo.apply(preview, preview.defaults) }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException)
            assertNull(db.bookDao().getById(a)?.rating)
        }

    @Test fun readingProfileRoundTripRetainsReadRatingsAndExplicitOverrideProvenance() =
        runBlocking {
            val id = add("c")
            val started = Instant.parse("2025-03-01T16:22:09Z")
            val readId =
                db.trackingDao().insertReadThrough(
                    ReadThroughEntity(
                        bookId = id,
                        startedAt = started,
                        endedAt = started.plusSeconds(600),
                        outcome = ReadThroughOutcome.FINISHED,
                        rating = 4.0,
                    ),
                )
            db.trackingDao().refreshRating(id)
            val exports =
                ExportRepository(db) {
                    com.kmab.deft.core.model
                        .TrackingPreferences()
                }

            suspend fun exported() =
                ReadingImportFile.parse(
                    ProfileExporter(
                        exports.snapshot(null),
                    ).model(ExportPrivacy(), "1.0", started).toString().byteInputStream(),
                )
            val derived = exported()
            db.trackingDao().setRatingOverride(id, 2.5)
            db.trackingDao().refreshRating(id)
            val manual = exported()
            db.trackingDao().deleteReadThrough(readId)
            val preview = repo.preview(derived)
            repo.apply(preview, mapOf(0 to ImportDecision(id, true)))
            assertNull(db.bookDao().getById(id)?.ratingOverride)
            assertEquals(4.0, db.bookDao().getById(id)?.rating)
            repeat(2) {
                repo.apply(repo.preview(manual), mapOf(0 to ImportDecision(id, true)))
            }
            assertEquals(
                4.0,
                db
                    .trackingDao()
                    .getReadThroughs(id)
                    .single()
                    .rating,
            )
            assertEquals(2.5, db.bookDao().getById(id)?.ratingOverride)
        }

    @Test fun profileWithUpdatedOutcomeReusesTheOriginalReadThrough() =
        runBlocking {
            val id = add("a")
            val start = Instant.parse("2025-05-02T12:00:00Z")
            val readId = db.trackingDao().insertReadThrough(ReadThroughEntity(bookId = id, startedAt = start))
            val exported = fixture("profile-v1.json")
            val attempt = ImportedAttempt(start, start.plusSeconds(900), ReadThroughOutcome.FINISHED)
            val source = exported.books.single().copy(hash = "a".repeat(64), attempts = listOf(attempt))
            val preview = repo.preview(exported.copy(books = listOf(source)))
            repo.apply(preview, preview.defaults)
            assertEquals(
                ReadThroughOutcome.IN_PROGRESS,
                db
                    .trackingDao()
                    .getReadThroughs(id)
                    .single()
                    .outcome,
            )
            repo.apply(repo.preview(preview.file), mapOf(0 to ImportDecision(id, true)))
            val updated = db.trackingDao().getReadThroughs(id).single()
            assertEquals(readId, updated.id)
            assertEquals(ReadThroughOutcome.FINISHED, updated.outcome)
        }

    @Test fun optionalNoteRoundTripsWithoutQuotedContextAndRequiresItsOriginalFile() =
        runBlocking {
            val id = add("a")
            val other = add("b")
            val now = Instant.parse("2026-01-03T12:00:00Z")
            val original = insertAnnotatedPassage(id, now)
            val exporter = exporter(id)
            val text = exporter.model(ExportPrivacy(notes = true), "1.0", now).toString()
            assertTrue("anchor" in text)
            assertTrue("personal note" in text)
            assertTrue("secret quote" !in text && "private context" !in text)
            assertTrue("anchor" !in exporter.model(ExportPrivacy(), "1.0", now).toString())
            val quotes = exporter.model(ExportPrivacy(quotes = true), "1.0", now).toString()
            assertTrue("secret quote" in quotes && "personal note" !in quotes && "private context" !in quotes)
            val file = ReadingImportFile.parse(text.byteInputStream())
            repo.apply(repo.preview(file), mapOf(0 to ImportDecision(id)))
            assertEquals(1, db.highlightDao().getNotesForBook(id).size)
            repo.apply(repo.preview(file), mapOf(0 to ImportDecision(other)))
            assertTrue(db.highlightDao().getNotesForBook(other).isEmpty())
            db.highlightDao().remove(original)
            repeat(2) { repo.apply(repo.preview(file), mapOf(0 to ImportDecision(id))) }
            val imported = db.highlightDao().getNotesForBook(id).single()
            assertEquals("personal note", imported.note)
            assertTrue("domRange" in imported.locator && "secret" !in imported.locator)
            val locations = org.json.JSONObject(imported.locator).getJSONObject("locations")
            assertEquals(-123, locations.getInt("deftConverterVersion"))
            assertEquals(0.3, imported.totalProgression, 0.0)
            val exportedAgain = exporter(id).model(ExportPrivacy(notes = true), "1.0", now)
            val again = ReadingImportFile.parse(exportedAgain.toString().byteInputStream())
            assertEquals(
                file.books
                    .single()
                    .annotations
                    .single()
                    .key,
                again.books
                    .single()
                    .annotations
                    .single()
                    .key,
            )
            repo.apply(repo.preview(again), mapOf(0 to ImportDecision(id)))
            assertEquals(1, db.highlightDao().getNotesForBook(id).size)
            exportedAgain
                .getJSONArray("books")
                .getJSONObject(0)
                .getJSONArray("annotations")
                .getJSONObject(0)
                .remove("anchor")
            val legacy = ReadingImportFile.parse(exportedAgain.toString().byteInputStream())
            assertTrue(
                legacy.books
                    .single()
                    .annotations
                    .isEmpty(),
            )
        }

    private suspend fun exporter(id: Long): ProfileExporter {
        val exports =
            ExportRepository(db) {
                com.kmab.deft.core.model
                    .TrackingPreferences()
            }
        return ProfileExporter(exports.snapshot(setOf(id)))
    }

    private suspend fun insertAnnotatedPassage(
        id: Long,
        now: Instant,
    ): Long {
        val locator = """{"href":"chapter.xhtml","type":"application/xhtml+xml",
            "locations":{"deftConverterVersion":-123,"domRange":{
            "start":{"cssSelector":"#p","textNodeIndex":0,"charOffset":1},
            "end":{"cssSelector":"#p","textNodeIndex":0,"charOffset":5},"text":"secret quote"}},
            "text":{"highlight":"secret quote","before":"private context"}}"""
        return db.highlightDao().insert(
            com.kmab.deft.core.database.entity.HighlightEntity(
                bookId = id,
                locator = locator,
                text = "secret quote",
                color = com.kmab.deft.core.model.HighlightColor.PURPLE,
                note = "personal note",
                totalProgression = 0.3,
                createdAt = now,
                updatedAt = now,
            ),
        )
    }

    private suspend fun add(
        hash: String,
        rating: Double? = null,
    ) = db.bookDao().insert(
        BookEntity(
            contentHash = hash.repeat(64),
            format = BookFormat.EPUB,
            title = "Catalog, title",
            sortTitle = "catalog, title",
            isbn13 = "9780807008096",
            rating = rating,
            ratingOverride = rating,
            addedAt = Instant.EPOCH,
        ),
    )

    private fun fixture(name: String) = javaClass.getResourceAsStream("/$name")!!.use(ReadingImportFile::parse)
}
