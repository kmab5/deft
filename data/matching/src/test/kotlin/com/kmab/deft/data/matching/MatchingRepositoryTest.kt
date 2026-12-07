package com.kmab.deft.data.matching

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.database.entity.MatchingQueueEntity
import com.kmab.deft.core.model.BookFormat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MatchingRepositoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var repository: MatchingRepository
    private val numbers = listOf("9780618640157", "9780441172719")
    private val candidate =
        Edition(
            "OL3404981M",
            "OL27448W",
            "The Lord of the Rings",
            listOf("J.R.R. Tolkien"),
            numbers.take(1),
            "2005",
            null,
        )
    private var searches = 0
    private var search: suspend (Lookup) -> SearchResult = { SearchResult(listOf(candidate), true) }

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val provider =
            object : EditionProvider {
                override suspend fun search(lookup: Lookup): SearchResult {
                    searches++
                    return search.invoke(lookup)
                }

                override suspend fun isbns(numbers: List<String>): SearchResult = error("Unexpected batch")

                override suspend fun cover(id: Long): ByteArray = error("Unexpected cover request")
            }
        repository = MatchingRepository(db, provider, context)
        repository.consent(false)
    }

    @After fun close() {
        db.close()
    }

    private suspend fun book(
        id: Int,
        title: String = candidate.title,
    ): Long {
        val book =
            db.bookDao().insert(
                BookEntity(
                    contentHash = "hash-$id",
                    format = BookFormat.EPUB,
                    title = title,
                    sortTitle = title,
                    isbn13 = numbers[id],
                    addedAt = Instant.EPOCH,
                ),
            )
        db.authorDao().setBookAuthors(book, listOf("J. R. R. Tolkien"))
        return book
    }

    @Test fun failedPdfLookupKeepsProcessingAndCanBeRetriedAlone() =
        runBlocking {
            val first =
                db.bookDao().insert(
                    BookEntity(
                        contentHash = "pdf",
                        format = BookFormat.PDF,
                        title = "Algorithm",
                        sortTitle = "algorithm",
                        addedAt = Instant.EPOCH,
                    ),
                )
            val second = book(1)
            val ids = listOf(first, second)
            repository.prepare(ids)
            repository.consent(true)
            search = {
                if (it.title == "Algorithm") throw IOException("Unreadable response")
                SearchResult(emptyList(), true)
            }
            val progress = mutableListOf<Pair<Int, Int>>()
            val error = repository.run(ids) { checked, total -> progress.add(checked to total) }
            assertEquals(true, error?.contains("1 lookup failed"))
            assertEquals(listOf(0 to 2, 1 to 2, 2 to 2), progress)
            assertEquals(FAILED, db.matchingDao().entry(first)?.status)
            assertEquals(NONE, db.matchingDao().entry(second)?.status)
            search = { SearchResult(emptyList(), true) }
            repository.run(ids)
            assertEquals(3, searches)
            assertEquals(NONE, db.matchingDao().entry(first)?.status)
        }

    @Test fun offlineLeavesTheRestUncheckedAndRemovingQueuedBooksPreservesSavedEdition() =
        runBlocking {
            val first = book(0)
            val second = book(1)
            val ids = listOf(first, second)
            repository.prepare(ids)
            repository.consent(true)
            search = { throw java.net.UnknownHostException() }
            assertEquals(true, repository.run(ids)?.startsWith("Offline"))
            assertEquals(UNCHECKED, db.matchingDao().entry(second)?.status)
            search = { SearchResult(listOf(candidate), true) }
            repository.run(listOf(second))
            repository.confirm(second, candidate.id)
            repository.removeFromQueue(ids)
            assertEquals(emptyList<MatchingBook>(), repository.books.first())
            assertEquals(candidate.id, db.matchingDao().getMatch(second)?.editionId)
            repository.run(emptyList())
            assertEquals(2, searches)
        }

    @Test fun manualMatchIsSeparateFromMetadataAndRequiresConsent() =
        runBlocking {
            val id = book(0, "Local title")
            search = { SearchResult(listOf(candidate.copy(authors = listOf("Other Writer", "J.R.R. Tolkien"))), true) }
            repository.prepare(listOf(id))
            assertThrows(IllegalStateException::class.java) { runBlocking { repository.run(listOf(id)) } }
            assertEquals(0, searches)
            repository.consent(true)
            repository.run(listOf(id))
            assertEquals(REVIEW, db.matchingDao().entry(id)?.status)
            assertNull(db.matchingDao().getMatch(id))
            repository.confirm(id, candidate.id)
            assertEquals(candidate.id, db.matchingDao().getMatch(id)?.editionId)
            assertNull(db.bookDao().getById(id)?.titleOverride)
            repository.apply(id, title = true, authors = false)
            assertEquals(candidate.title, db.bookDao().getById(id)?.titleOverride)
            assertEquals(listOf("J. R. R. Tolkien"), db.bookDao().getAuthorNames(id))
            repository.apply(id, title = false, authors = true)
            assertEquals(listOf("Other Writer", "J. R. R. Tolkien"), db.bookDao().getAuthorNames(id))
            assertFalse(db.organizationDao().authorLinks().all { it.overridden })
            assertNull(db.bookDao().getById(id)?.coverOverridePath)
        }

    @Test fun originalFieldsCanBeRestoredIndependentlyWhileKeepingTheConfirmedEdition() =
        runBlocking {
            val id = book(0, "Local title")
            search = { SearchResult(listOf(candidate.copy(authors = listOf("New Author"))), true) }
            repository.consent(true)
            repository.prepare(listOf(id))
            repository.run(listOf(id))
            repository.confirm(id, candidate.id)
            repository.apply(id, title = true, authors = true)
            db.matchingDao().changeCover(id, "/private/cover")
            val before = repository.books.first().single()
            assertEquals("Local title", before.originalTitle)
            assertEquals(listOf("J. R. R. Tolkien"), before.originalAuthors)
            assertEquals(listOf("New Author"), before.authors)
            repository.restoreOriginal(id, title = true, authors = false, cover = false)
            assertNull(db.bookDao().getById(id)?.titleOverride)
            assertEquals(
                com.kmab.deft.core.model
                    .sortTitle("Local title"),
                db.bookDao().getById(id)?.sortTitle,
            )
            assertEquals(listOf("New Author"), db.bookDao().getAuthorNames(id))
            assertEquals("/private/cover", db.bookDao().getById(id)?.coverOverridePath)
            repository.restoreOriginal(id, title = false, authors = true, cover = true)
            assertEquals(listOf("J. R. R. Tolkien"), db.bookDao().getAuthorNames(id))
            assertEquals(candidate.id, db.matchingDao().getMatch(id)?.editionId)
            assertNull(db.bookDao().getById(id)?.coverOverridePath)
        }

    @Test fun remainingLibrarySearchPreservesMatchesAndAllBooksRequiresReviewBeforeReplacingThem() =
        runBlocking {
            val first = book(0)
            val second = book(1)
            repository.consent(true)
            repository.prepare(listOf(first))
            repository.run(listOf(first))
            repository.confirm(first, candidate.id)
            assertEquals(listOf(second), repository.prepareCatalog(unmatchedOnly = true))
            assertEquals(MATCHED, db.matchingDao().entry(first)?.status)
            assertEquals(listOf(first, second), repository.prepareCatalog(unmatchedOnly = false))
            assertEquals(UNCHECKED, db.matchingDao().entry(first)?.status)
            assertEquals(candidate.id, db.matchingDao().getMatch(first)?.editionId)
            repository.run(listOf(first))
            assertEquals(REVIEW, db.matchingDao().entry(first)?.status)
            assertEquals(candidate.id, db.matchingDao().getMatch(first)?.editionId)
        }

    @Test fun globalResumeExcludesIgnoredAndOutOfScopeMatchesAndCountsOnlyActualRequests() =
        runBlocking {
            val matched = book(0)
            val remaining = book(1)
            repository.consent(true)
            repository.prepare(listOf(matched))
            repository.run(listOf(matched))
            repository.confirm(matched, candidate.id)
            repository.recheck(matched)
            search = { throw IOException("offline") }
            repository.run(listOf(matched))
            assertEquals(listOf(remaining), repository.prepareCatalog(unmatchedOnly = true))
            val progress = mutableListOf<Pair<Int, Int>>()
            search = { SearchResult(emptyList(), true) }
            repository.run(emptyList()) { checked, total -> progress.add(checked to total) }
            assertEquals(listOf(0 to 1, 1 to 1), progress)
            assertEquals(FAILED, db.matchingDao().entry(matched)?.status)
            repository.recheck(remaining)
            db.bookDao().setIgnored(remaining, true)
            val before = searches
            repository.run(emptyList())
            assertEquals(before, searches)
            assertEquals(UNCHECKED, db.matchingDao().entry(remaining)?.status)
        }

    @Test fun restoreRemovesOnlyUnreferencedMatchedCover() =
        runBlocking {
            val first = book(0)
            val second = book(1)
            val dir = File(context.filesDir, "covers").apply { mkdirs() }
            val file = File(dir, "matched-46dc67e1-39ca-4db4-8147-9f4748d03679.jpg").apply { writeText("image") }
            db.matchingDao().changeCover(first, file.absolutePath)
            db.matchingDao().changeCover(second, file.absolutePath)
            repository.restoreOriginal(first, title = false, authors = false, cover = true)
            assertEquals(true, file.exists())
            repository.restoreOriginal(second, title = false, authors = false, cover = true)
            assertEquals(false, file.exists())
        }

    @Test fun busyOrUnavailableProviderPausesAfterOneRequestUntilExplicitResume() =
        runBlocking {
            val ids = listOf(book(0), book(1))
            repository.prepare(ids)
            repository.consent(true)
            listOf(429, 502, 503, 504).forEachIndexed { index, status ->
                search = { throw httpFailure(status) }
                assertEquals(true, repository.run(ids)?.contains("Resume later"))
                assertEquals(index + 1, searches)
                assertEquals(FAILED, db.matchingDao().entry(ids.first())?.status)
                assertEquals(UNCHECKED, db.matchingDao().entry(ids.last())?.status)
            }
            search = { SearchResult(emptyList(), true) }
            assertNull(repository.run(ids))
            assertEquals(listOf(NONE, NONE), repository.books.first().map { it.entry.status })
        }

    @Test fun failedNameResolutionGivesAnExplicitOfflineMessageWithoutLeakingTheHostname() {
        val message = lookupError(java.net.UnknownHostException("raw DNS failure"))
        assertEquals("Offline or unable to connect to Open Library. Check your connection and retry.", message)
    }

    @Test fun openingOneQueuedBookRequiresManualConfirmation() =
        runBlocking {
            val id = book(0)
            val second = book(1)
            repository.prepare(listOf(id, second))
            repository.prepare(listOf(id))
            repository.consent(true)
            repository.run(listOf(id))
            assertEquals(REVIEW, db.matchingDao().entry(id)?.status)
            assertNull(db.matchingDao().getMatch(id))
            assertEquals(UNCHECKED, db.matchingDao().entry(second)?.status)
        }

    @Test fun stoppedQueueKeepsCompletedWorkAndNeedsExplicitResume() =
        runBlocking {
            val first = book(0)
            val second = book(1)
            val ids = listOf(first, second)
            val started = CompletableDeferred<Unit>()
            search = { lookup ->
                if (lookup.isbn == numbers[1]) {
                    started.complete(Unit)
                    awaitCancellation()
                }
                SearchResult(listOf(candidate), true)
            }
            repository.prepare(ids)
            repository.consent(true)
            val job = launch { repository.run(ids) }
            started.await()
            job.cancelAndJoin()
            assertEquals(REVIEW, db.matchingDao().entry(first)?.status)
            assertEquals(UNCHECKED, db.matchingDao().entry(second)?.status)
            repository.prepare(ids)
            assertEquals(2, searches)
            search = { throw IOException("Offline") }
            repository.run(ids)
            assertEquals(FAILED, db.matchingDao().entry(second)?.status)
            search = { SearchResult(emptyList(), true) }
            repository.run(ids)
            assertEquals(NONE, db.matchingDao().entry(second)?.status)
            assertEquals(REVIEW, db.matchingDao().entry(first)?.status)
            assertNull(db.matchingDao().getMatch(first))
        }

    @Test fun bulkLookupLeavesAUniqueExactIsbnHitInReviewUntilTheReaderConfirms() =
        runBlocking {
            val exact = book(0)
            val ids = listOf(exact, book(1))
            repository.prepare(ids)
            // A row queued by an earlier version still carries the automatic flag.
            db.matchingDao().queue(MatchingQueueEntity(exact, UNCHECKED, "[]", true))
            repository.consent(true)
            assertNull(repository.run(ids))
            val row = requireNotNull(db.matchingDao().entry(exact))
            assertEquals(REVIEW, row.status)
            assertFalse(row.automatic)
            assertEquals(listOf(candidate), decodeCandidates(row.candidates))
            assertEquals(
                candidate,
                decodeCandidates(row.candidates).suggested(
                    repository.books
                        .first()
                        .first()
                        .local,
                ),
            )
            ids.forEach { assertNull(db.matchingDao().getMatch(it)) }
            repository.confirm(exact, candidate.id)
            assertEquals(MATCHED, db.matchingDao().entry(exact)?.status)
            assertEquals(candidate.id, db.matchingDao().getMatch(exact)?.editionId)
        }

    @Test fun exactIsbnHitIsOfferedFirstAmongSeveralCandidates() =
        runBlocking {
            val ids = listOf(book(0), book(1))
            val other = candidate.copy(id = "OL42M", title = "The Fellowship of the Ring")
            search = { SearchResult(listOf(other, candidate), true) }
            repository.prepare(ids)
            repository.consent(true)
            repository.run(ids)
            val stored = ids.map { id -> decodeCandidates(db.matchingDao().entry(id)!!.candidates).map { it.id } }
            assertEquals(listOf(listOf(candidate.id, other.id), listOf(other.id, candidate.id)), stored)
            ids.forEach { assertNull(db.matchingDao().getMatch(it)) }
        }
}
