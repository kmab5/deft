package com.kmab.deft.feature.reader

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.database.entity.HighlightEntity
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.HighlightColor
import com.kmab.deft.library.notes.NotesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReaderAnnotationPersistenceTest {
    @Test fun explicitSaveSurvivesReopenWhileSelectionCancelAndFailedSaveNeverLoseDraft(): Unit =
        runBlocking {
            val db =
                Room
                    .inMemoryDatabaseBuilder(
                        ApplicationProvider.getApplicationContext<Context>(),
                        AppDatabase::class.java,
                    ).build()
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            try {
                val bookId = db.bookDao().insert(book())
                val repository = NotesRepository(db)
                val messages = mutableListOf<String>()
                val controller = ReaderAnnotations(scope, repository, messages::add)
                controller.observe(bookId)
                val locator =
                    parseLocator(
                        """
                        {"href":"chapter.xhtml","type":"application/xhtml+xml",
                        "text":{"highlight":"A passage"}}
                        """.trimIndent(),
                    )!!
                controller.select(bookId, locator, highlight = true)
                assertTrue(repository.observeHighlights(bookId).first().isEmpty())
                controller.dismiss()
                assertNull(controller.state.value.draft)
                controller.select(bookId, locator, highlight = false)
                val draft =
                    controller.state.value.draft!!
                        .copy(note = "Remember")
                controller.save(draft)
                controller.save(draft)
                withTimeout(
                    5_000,
                ) { controller.state.first { !it.busy && it.draft == null && it.highlights.size == 1 } }
                val reopened = NotesRepository(db).observeHighlights(bookId).first().single()
                assertEquals("Remember", reopened.note)
                assertEquals(HighlightColor.NONE, reopened.color)
                assertTrue(readerDecorations(listOf(reopened)).isEmpty())
                controller.edit(reopened.id)
                controller.save(
                    controller.state.value.draft!!
                        .copy(bookId = -1),
                )
                withTimeout(5_000) { controller.state.first { !it.busy } }
                assertNotNull(controller.state.value.draft)
                assertTrue(messages.any { it.contains("could not be saved") })
                assertEquals(1, repository.observeHighlights(bookId).first().size)
                controller.delete()
                withTimeout(
                    5_000,
                ) { controller.state.first { !it.busy && it.draft == null && it.highlights.isEmpty() } }
            } finally {
                scope.cancel()
                db.close()
            }
        }

    @Test fun twoUnresolvedNotesCanBeReattachedToOneReplacementWithoutMerging() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
            try {
                val id = db.bookDao().insert(book().copy(format = BookFormat.TXT))
                val repository = NotesRepository(db)
                val action = PassageReattachment(this, repository) {}
                val replacement = requireNotNull(parseLocator(NEW_SELECTION))
                for ((index, noteId) in listOf(1 to 1L, 2 to -42L)) {
                    val old =
                        """{"href":"old-$index.xhtml","type":"application/xhtml+xml",""" +
                            """"locations":{"deftPassageNeedsLocating":true}}"""
                    db.highlightDao().insert(
                        HighlightEntity(
                            id = noteId,
                            bookId = id,
                            locator = old,
                            text = "Original $index",
                            color = HighlightColor.AMBER,
                            note = "Memo $index",
                            totalProgression = 0.0,
                            createdAt = Instant.EPOCH,
                            updatedAt = Instant.EPOCH,
                        ),
                    )
                    val note = requireNotNull(db.highlightDao().findById(noteId))
                    action.restoreRequest(
                        com.kmab.deft.library.notes
                            .requestPassageLocation(note.locator, noteId),
                    )
                    assertEquals(noteId, action.id.value)
                    assertTrue(action.select(replacement))
                    action.save(note, replacement)
                    withTimeout(5_000) {
                        repository.observeHighlights(id).first { rows ->
                            rows.any { it.id == noteId && it.text == "Replacement" }
                        }
                    }
                }
                val saved = repository.observeHighlights(id).first()
                assertEquals(setOf("Memo 1", "Memo 2"), saved.map { it.note }.toSet())
                assertTrue(
                    saved.none {
                        com.kmab.deft.library.notes
                            .passageNeedsLocating(it.locator)
                    },
                )
            } finally {
                db.close()
            }
        }

    private fun book() =
        BookEntity(
            contentHash = "book",
            format = BookFormat.EPUB,
            title = "Book",
            sortTitle = "Book",
            addedAt = Instant.EPOCH,
        )
}

private const val NEW_SELECTION =
    """{"href":"chapter.xhtml","type":"application/xhtml+xml","text":{"highlight":"Replacement"}}"""
