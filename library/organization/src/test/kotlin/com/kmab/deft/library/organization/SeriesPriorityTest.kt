package com.kmab.deft.library.organization

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SeriesPriorityTest : OrganizationFixture() {
    @Test fun readerMadeSeriesReceivesSuggestionsInsteadOfANewAutomaticSeries() =
        runBlocking {
            val reader = repo.saveCategory(name = "Space Saga", typeIds = setOf(1))
            val kept = book("Kept", " space   saga ", 1.0)
            val removed = book("Removed", "Space Saga", 2.0)
            book("Hidden", "Space Saga", 3.0, ignored = true)
            repo.addBooks(reader, setOf(removed))
            repo.removeMember(reader, removed)
            repo.autoFill()
            repo.autoFill()
            val summary = repo.get().categories.single()
            assertEquals(reader, summary.category.id)
            assertFalse(summary.category.autoCreated)
            assertTrue(summary.needsReview)
            assertEquals(listOf(kept), summary.books.map { it.book.book.id })
            assertEquals(listOf(1.0), summary.books.map { it.membership.position })
            assertTrue(summary.books.all { it.membership.suggested })
            assertEquals(listOf(kept), db.organizationDao().members(reader).map { it.bookId })
            assertTrue(db.organizationDao().seriesAliases().isEmpty())
        }

    @Test fun lowestReaderMadeSeriesWinsAndOtherTypesAreNotMatched() =
        runBlocking {
            val plain = repo.saveCategory(name = "Saga")
            val first = repo.saveCategory(name = "Saga", typeIds = setOf(1))
            val second = repo.saveCategory(name = "saga", typeIds = setOf(1))
            val book = book("Book", "Saga", 1.0)
            repo.autoFill()
            assertEquals(3, repo.get().categories.size)
            assertEquals(listOf(book), db.organizationDao().members(first).map { it.bookId })
            assertTrue(db.organizationDao().members(plain).isEmpty())
            assertTrue(db.organizationDao().members(second).isEmpty())
        }

    @Test fun existingDuplicateKeepsItsBooksWhileNewBooksJoinTheReaderMadeSeries() =
        runBlocking {
            val old = book("Old", "Saga", 1.0)
            repo.autoFill()
            val automatic =
                repo
                    .get()
                    .categories
                    .single()
                    .category.id
            val reader = repo.saveCategory(name = "Saga", typeIds = setOf(1))
            val new = book("New", "Saga", 2.0)
            repo.autoFill()
            repo.autoFill()
            val categories = repo.get().categories
            assertEquals(2, categories.size)
            val kept = categories.single { it.category.id == automatic }
            val chosen = categories.single { it.category.id == reader }
            assertTrue(kept.category.autoCreated)
            assertFalse(chosen.category.autoCreated)
            assertEquals(listOf(old), kept.books.map { it.book.book.id })
            assertEquals(listOf(new), chosen.books.map { it.book.book.id })
            assertTrue(
                chosen.books
                    .single()
                    .membership.suggested,
            )
            assertEquals(
                listOf(automatic),
                db.organizationDao().seriesAliases().map { it.categoryId },
            )
        }

    @Test fun aliasOfRenamedAutomaticSeriesStillOutranksReaderMadeSeries() =
        runBlocking {
            val first = book("First", "Original", 1.0)
            repo.autoFill()
            val automatic =
                repo
                    .get()
                    .categories
                    .single()
                    .category.id
            repo.saveCategory(automatic, "Renamed", typeIds = setOf(1))
            val reader = repo.saveCategory(name = "Original", typeIds = setOf(1))
            val second = book("Second", "Original", 2.0)
            repo.autoFill()
            assertEquals(
                setOf(first, second),
                db
                    .organizationDao()
                    .members(automatic)
                    .map { it.bookId }
                    .toSet(),
            )
            assertTrue(db.organizationDao().members(reader).isEmpty())
        }
}
