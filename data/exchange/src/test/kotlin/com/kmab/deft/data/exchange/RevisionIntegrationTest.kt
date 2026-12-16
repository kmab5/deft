package com.kmab.deft.data.exchange

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.BookAuthorEntity
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.database.entity.EditionMatchEntity
import com.kmab.deft.core.database.entity.ImportUndoEntity
import com.kmab.deft.core.model.BookFormat
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class RevisionIntegrationTest {
    private val db =
        Room
            .inMemoryDatabaseBuilder(
                ApplicationProvider.getApplicationContext(),
                AppDatabase::class.java,
            ).build()
    private val repo = ProfileRevisionRepository(db)

    @After fun close() = db.close()

    @Test fun replacementRescanAndConflictAwareRevert() =
        runBlocking {
            val hash = "a".repeat(64)
            val original =
                profile(
                    """{"books":[{"contentHash":"$hash","title":"Old","authors":["Writer"]}],
            "categories":[{"name":"Series","members":[{"contentHash":"$hash"}],"types":["Series"]}]}""",
                )
            seed(original)
            val edited =
                profile(
                    """{"books":[{"contentHash":"$hash","title":"New","authors":[]}],
            "categories":[{"name":"Series","members":[]}]}""",
                )
            val preview = repo.preview(original, edited)
            assertEquals(3, preview.changes.size)
            repo.apply(preview, preview.changes.toSet())
            val summaries = repo.undoPreview().associate { it.group to (it.imported to it.restore) }
            assertEquals("New" to "Old (file title)", summaries["Titles"])
            assertEquals("No authors" to "Writer (file credits)", summaries["Author credits"])
            assertTrue(repo.preview(original, edited).changes.isEmpty())
            assertTrue(db.organizationDao().members().isEmpty())
            assertEquals(1, db.organizationDao().exclusions().size)
            assertEquals(1, db.organizationDao().typeLinks().size)
            val book = requireNotNull(db.bookDao().findByHash(hash))
            db.authorDao().setBookAuthors(book.id, listOf("Rescanned"))
            assertTrue(
                db
                    .localRevision()
                    .books
                    .getValue(hash)
                    .getValue(AUTHORS)
                    .jsonArray
                    .isEmpty(),
            )
            db.matchingDao().changeTitle(book.id, "Later", "later")
            val records = repo.history()
            assertEquals(1 to 1, repo.revert(records.map { it.id }.toSet()))
            assertEquals(
                "Rescanned",
                db
                    .localRevision()
                    .books
                    .getValue(hash)
                    .getValue(AUTHORS)
                    .jsonArray
                    .single()
                    .jsonPrimitive.content,
            )
            assertTrue(
                repo
                    .preview(original, edited)
                    .changes
                    .single { it.field == TITLE }
                    .conflict,
            )
            assertEquals("Later", db.bookDao().getById(book.id)?.titleOverride)
        }

    @Test fun legacyAuthorUndoReadsTheNumericCreditList() =
        runBlocking {
            val hash = "a".repeat(64)
            seed(profile("""{"books":[{"contentHash":"$hash","title":"Book","authors":["Writer"]}]}"""))
            val book = requireNotNull(db.bookDao().findByHash(hash))
            val prior = db.authorDao().getOrCreate("First")
            val applied = db.authorDao().getOrCreate("Second")
            db.organizationDao().putAuthorLinks(listOf(BookAuthorEntity(book.id, applied, 0, true, "Second")))
            db.matchingDao().logImport(
                ImportUndoEntity(
                    batch = "1.3",
                    hash = hash,
                    label = "Book",
                    field = AUTHORS,
                    previous = "[$prior]",
                    applied = "[$applied]",
                ),
            )
            val entry = repo.history().single()
            assertEquals("First", repo.undoPreview().single().restore)
            assertEquals(1 to 0, repo.revert(setOf(entry.id)))
            assertEquals(listOf("First"), db.bookDao().getAuthorNames(book.id))
        }

    @Test fun partialProfileAndStalePreviewCannotRemoveUnrelatedData() =
        runBlocking {
            val h = "b".repeat(64)
            val missing = "c".repeat(64)
            val original =
                profile(
                    """{"books":[{"contentHash":"$h","title":"Original","authors":[],
                "editionMatch":{"provider":"openlibrary","editionId":"OL1M","workId":"OL1W"}}],
                "categories":[{"name":"Keep","members":[{"contentHash":"$h"}],"types":["Series"]}]}""",
                )
            seed(original)
            val edits =
                profile(
                    """{"books":[{"contentHash":"$h","title":"Edited"}],
                "categories":[{"name":"Keep","members":[{"contentHash":"$missing"}]}]}""",
                )
            val single = repo.preview(null, edits)
            assertEquals(TITLE, single.changes.single().field)
            assertTrue(single.issues.single().contains("unresolved"))
            val book = requireNotNull(db.bookDao().findByHash(h))
            db.matchingDao().changeTitle(book.id, "New local title", "new local title")
            assertTrue(runCatching { repo.apply(single, single.changes.toSet()) }.isFailure)
            assertTrue(repo.history().isEmpty())
            assertEquals(1, db.organizationDao().members().size)
            assertEquals("OL1M", db.matchingDao().getMatch(book.id)?.editionId)
            val compared = repo.preview(original, edits)
            assertTrue(compared.changes.single { it.field == TITLE }.conflict)
            val clear = compared.changes.single { it.group == "clear edition" }
            repo.apply(compared, setOf(clear))
            val item = repo.history().single()
            assertEquals(1 to 0, repo.revert(setOf(item.id)))
            assertEquals("OL1W", db.matchingDao().getMatch(book.id)?.workId)
        }

    @Test fun privateProfilesRoundTripWhenSupplied() =
        runBlocking {
            val paths = listOf("DEFT_ORIGINAL_PROFILE", "DEFT_EDITED_PROFILE").map(System::getenv)
            assumeNotNull(*paths.toTypedArray())
            val (original, edited) = paths.map { File(requireNotNull(it)).inputStream().use(ProfileRevision::read) }
            assertTrue(edited.issues.toString(), edited.issues.isEmpty())
            seed(original)
            val review = repo.preview(original, edited)
            assertTrue(review.changes.isNotEmpty())
            assertFalse(
                review.changes
                    .filter { it.conflict }
                    .take(2)
                    .toString(),
                review.changes.any { it.conflict },
            )
            repo.apply(review, review.changes.toSet())
            assertTrue(repo.preview(original, edited).changes.isEmpty())
            assertEquals(edited.categories, db.localRevision().categories)
            val history = repo.history()
            assertEquals(history.size to 0, repo.revert(history.map { it.id }.toSet()))
            assertEquals(original.books, db.localRevision().books)
        }

    private fun profile(body: String): ProfileRevision =
        ProfileRevision.read(("{\"schemaVersion\":1," + body.drop(1)).byteInputStream())

    private suspend fun seed(profile: ProfileRevision) =
        db.withTransaction {
            profile.books.forEach { (hash, row) ->
                val title = row.getValue(TITLE).jsonPrimitive.content
                val id =
                    db.bookDao().insert(
                        BookEntity(
                            contentHash = hash,
                            title = title,
                            sortTitle = title,
                            format = BookFormat.EPUB,
                            addedAt = Instant.EPOCH,
                        ),
                    )
                db.authorDao().setBookAuthors(id, row.getValue(AUTHORS).jsonArray.map { it.jsonPrimitive.content })
                row[EDITION]?.jsonObject?.let { db.matchingDao().save(it.match(id, title)) }
            }
            val review = repo.preview(null, ProfileRevision(emptyMap(), profile.categories))
            if (review.changes.isNotEmpty()) repo.apply(review, review.changes.toSet())
        }

    private fun JsonObject.match(
        id: Long,
        title: String,
    ) = EditionMatchEntity(
        id,
        getValue("editionId").jsonPrimitive.content,
        getValue("workId").jsonPrimitive.content,
        title,
        "[]",
        get("isbn10")?.jsonPrimitive?.content,
        get("isbn13")?.jsonPrimitive?.content,
        null,
        null,
    )
}
