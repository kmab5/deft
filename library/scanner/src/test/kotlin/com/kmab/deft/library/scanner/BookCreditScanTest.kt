package com.kmab.deft.library.scanner

import com.kmab.deft.core.database.entity.BookContributorEntity
import com.kmab.deft.format.epub.TestEpubBuilder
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
class BookCreditScanTest : ScannerFixture() {
    @Test fun orderedAuthorOverridesSurviveRescanAndRestoreTheFileCredit() =
        runBlocking {
            tree.put("one", bytes = TestEpubBuilder().creator("Original").build())
            scan()
            val id = books().single().id
            val repo = BookRepository(db)
            val names = listOf("Smith, Jane", "T. Coauthor")
            repo.editAuthorCredits(id, names)
            scan()
            assertEquals(names, repo.observeBook(id).first()?.authorCredits)
            repo.editAuthorCredits(id, emptyList())
            assertEquals(emptyList<String>(), repo.getBook(id)?.authorCredits)
            repo.editAuthorCredits(id, null)
            assertEquals(listOf("Original"), repo.getBook(id)?.authorCredits)
        }

    @Test fun extractedContributorsKeepLocalChangesOnRescan() =
        runBlocking {
            tree.put("one", bytes = TestEpubBuilder().roleCredits().build())
            scan()
            val book = books().single()
            assertEquals("A. First, B. Second", book.authorsDisplay)
            val metadata = db.metadataDao()
            val credits = metadata.contributors(book.id)
            assertEquals(listOf("translator", "illustrator", "narrator"), credits.map { it.role })
            val corrected = credits.first().copy(name = "Corrected credit")
            metadata.insertContributor(corrected)
            metadata.removeContributor(credits.last())
            scan()
            assertEquals(listOf(corrected, credits[1]), metadata.contributors(book.id))
        }

    @Test fun legacyEpubBackfillsOnceAndKeepsExplicitEmptyContributorList() =
        runBlocking {
            listOf("original", "edited").forEach { name ->
                tree.put(name, bytes = TestEpubBuilder().title(name).roleCredits().build())
            }
            scan()
            db.openHelper.writableDatabase.execSQL("DELETE FROM book_contributors")
            db.openHelper.writableDatabase.execSQL("UPDATE books SET epubCreditsIndexed = 0")
            val original = books().single { it.title == "original" }.id
            val edited = books().single { it.title == "edited" }.id
            val metadata = db.metadataDao()
            val local = BookContributorEntity(edited, 0, "translator", "Local")
            metadata.insertContributor(local)
            metadata.removeContributor(local)
            db.authorDao().setBookAuthors(edited, listOf("Incorrect legacy author"))
            assertEquals(setOf(original, edited), metadata.pendingEpubCredits().toSet())
            scan()
            assertEquals(
                listOf("translator", "illustrator", "narrator"),
                metadata.contributors(original).map { it.role },
            )
            assertTrue(metadata.contributors(edited).isEmpty())
            assertEquals(listOf("A. First", "B. Second"), db.bookDao().getAuthorNames(edited))
            assertTrue(metadata.pendingEpubCredits().isEmpty())
            val reads = tree.opens
            scan()
            assertEquals(reads, tree.opens)
        }
}
