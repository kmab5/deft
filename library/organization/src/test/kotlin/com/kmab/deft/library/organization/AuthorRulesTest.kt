package com.kmab.deft.library.organization

import com.kmab.deft.core.database.entity.AuthorAliasEntity
import com.kmab.deft.core.model.AuthorNames
import com.kmab.deft.core.model.BookSort
import com.kmab.deft.core.model.ReadThroughOutcome
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuthorRulesTest : OrganizationFixture() {
    @Test fun bookCreditsKeepTheirPositionWhenAuthorListSortsAlphabetically() =
        runBlocking {
            val bookId = book("Book")
            db.authorDao().setBookAuthors(bookId, listOf("Zora Writer", "Ada Writer"))
            val snapshot = repo.get()
            assertEquals(listOf("Ada Writer", "Zora Writer"), snapshot.authors.map { it.author.name })
            val authors = snapshot.authors.associateBy { it.author.id }
            val book = snapshot.books.single()
            assertEquals(listOf("Zora Writer", "Ada Writer"), book.authorIds.map { authors.getValue(it).author.name })
        }

    @Test fun renamedAuthorsRetainAliasesForFutureScans() =
        runBlocking {
            val book = book("Book")
            db.authorDao().setBookAuthors(book, listOf("Le Guin, Ursula"))
            val author = db.authorDao().getOrCreate("Ursula Le Guin")
            repo.renameAuthor(author, "Ursula K. Le Guin")
            assertEquals(author, db.authorDao().getOrCreate("Le Guin, Ursula"))
            assertEquals(
                "Ursula K. Le Guin",
                repo
                    .get()
                    .authors
                    .single()
                    .author.name,
            )
            val other = db.authorDao().getOrCreate("Other Writer")
            invalid { repo.renameAuthor(other, "Ursula Le Guin") }
            invalid { repo.renameAuthor(other, "Ursula K. Le Guin") }
            invalid { repo.renameAuthor(author, " ") }
            invalid { repo.renameAuthor(999, "Nobody") }
        }

    @Test fun linkGroupsBooksWhileRescansAndUnlinkPreserveEffectiveCredits() =
        runBlocking {
            val book = book("Book")
            db.authorDao().setBookAuthors(book, listOf("Source Writer", "Target Writer", "Other Writer"))
            val source = db.authorDao().getOrCreate("Source Writer")
            val target = db.authorDao().getOrCreate("Target Writer")
            db.openHelper.writableDatabase.execSQL(
                "UPDATE book_authors SET overridden = 1 WHERE bookId = ? AND authorId = ?",
                arrayOf(book, source),
            )
            repo.renameAuthor(source, "Source Renamed")
            repo.mergeAuthors(source, target)
            assertEquals(listOf("Source Writer"), db.bookDao().getAuthorNames(book))
            assertEquals(source, db.authorDao().getOrCreate("Source Writer"))
            assertEquals(source, db.authorDao().getOrCreate("Source Renamed"))
            assertEquals(
                target,
                repo
                    .get()
                    .authors
                    .single()
                    .author.id,
            )
            db.authorDao().setBookAuthors(book, listOf("Source Writer", "Other Writer"))
            assertEquals(listOf("Source Writer"), db.bookDao().getAuthorNames(book))
            assertEquals(
                AuthorNames.normalizedKey("Target Writer"),
                repo
                    .get()
                    .authors
                    .single()
                    .author.normalizedName,
            )
            invalid { repo.mergeAuthors(target, target) }
            invalid { repo.mergeAuthors(source, target) }
            repo.setCatalogName(target, "goodreads", "A Writer")
            assertTrue(
                "A Writer" in
                    repo
                        .get()
                        .authors
                        .single()
                        .searchNames,
            )
            repo.unlinkAuthor(source)
            assertEquals(
                source,
                repo
                    .get()
                    .authors
                    .single()
                    .author.id,
            )
            assertEquals(listOf("Source Writer"), db.bookDao().getAuthorNames(book))
        }

    @Test fun legacyAliasesRecoverTheirCreditsAndCanBeSeparated() =
        runBlocking {
            val canonical = db.authorDao().getOrCreate("Samuel Clemens")
            db.authorDao().addAlias(AuthorAliasEntity("mark twain", canonical, recoverOnScan = true))
            val first = book("A")
            val other = book("B")
            db.authorDao().setBookAuthors(first, listOf("Mark Twain", "Another Writer"))
            db.authorDao().setBookAuthors(other, listOf("Samuel Clemens"))
            val recovered = db.authorDao().getOrCreate("Mark Twain")
            repo.setCatalogName(canonical, "hardcover", "S. L. Clemens")
            val books = db.bookDao().observeList(true, emptySet(), BookSort.TITLE).first()
            assertTrue(books.all { "Mark Twain" in it.authorSearchNames && "S. L. Clemens" in it.authorSearchNames })
            assertEquals("Mark Twain, Another Writer", books.first().authorsDisplay)
            assertEquals(
                2,
                repo
                    .get()
                    .authors
                    .first { it.author.id == canonical }
                    .stats.total,
            )
            repo.unlinkAuthor(recovered)
            val separate = db.bookDao().observeList(true, emptySet(), BookSort.TITLE).first()
            assertTrue("Mark Twain" !in separate.last().authorSearchNames)
            assertEquals(listOf("Mark Twain", "Another Writer"), db.bookDao().getAuthorNames(first))
        }

    @Test fun coAuthorsReceiveFullTimeAndIgnoredBooksDisappearWithoutLosingRows() =
        runBlocking {
            val visible = book("Visible", rating = 4.5)
            val ignored = book("Ignored", rating = 1.0, ignored = true)
            db.authorDao().setBookAuthors(visible, listOf("First Author", "Second Author"))
            db.authorDao().setBookAuthors(ignored, listOf("First Author", "Hidden Author"))
            val firstRead = read(visible, ReadThroughOutcome.FINISHED)
            session(visible, firstRead, 90)
            session(visible, firstRead, 120, browsing = true)
            session(visible, firstRead, 20)
            val hiddenRead = read(ignored, ReadThroughOutcome.FINISHED)
            session(ignored, hiddenRead, 180)
            val authors = repo.get().authors
            assertEquals(2, authors.size)
            authors.forEach {
                assertEquals(90L, it.stats.activeSeconds)
                assertEquals(4.5, it.stats.averageRating!!, 0.0)
                assertEquals(1, it.stats.finished)
                assertTrue(
                    it.books
                        .single()
                        .book.missing,
                )
            }
            db.bookDao().setIgnored(ignored, false)
            assertEquals(3, repo.get().authors.size)
        }
}
