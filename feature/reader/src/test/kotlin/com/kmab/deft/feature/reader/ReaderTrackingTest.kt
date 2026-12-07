package com.kmab.deft.feature.reader

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.datastore.TrackingSettingsRepository
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.BookState
import com.kmab.deft.core.model.ReaderOpenChoice
import com.kmab.deft.core.model.ReadingPosition
import com.kmab.deft.tracking.ReadThroughRepository
import com.kmab.deft.tracking.SessionRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReaderTrackingTest {
    @get:Rule val temp = TemporaryFolder()
    private lateinit var database: AppDatabase
    private lateinit var reads: ReadThroughRepository
    private lateinit var settings: TrackingSettingsRepository
    private lateinit var tracking: ReaderTracking
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var book = 0L
    private var other = 0L

    @Volatile private var elapsed = 0L
    private val epoch = Instant.parse("2026-11-20T12:00:00Z")
    private val position = ReadingPosition("page", 0.2, 20)

    @Before fun setup() =
        runBlocking {
            database =
                Room
                    .inMemoryDatabaseBuilder(
                        ApplicationProvider.getApplicationContext(),
                        AppDatabase::class.java,
                    ).build()
            reads = ReadThroughRepository(database)
            book =
                database.bookDao().insert(
                    BookEntity(
                        contentHash = "one",
                        format = BookFormat.EPUB,
                        title = "One",
                        sortTitle = "one",
                        addedAt = epoch,
                    ),
                )
            other =
                database.bookDao().insert(
                    BookEntity(
                        contentHash = "two",
                        format = BookFormat.EPUB,
                        title = "Two",
                        sortTitle = "two",
                        addedAt = epoch,
                    ),
                )
            settings =
                TrackingSettingsRepository(
                    PreferenceDataStoreFactory.create(scope = scope) {
                        temp.root.resolve("tracking.preferences_pb")
                    },
                )
            tracking =
                ReaderTracking(SessionRepository(database), reads, settings, scope) {
                    ReadingTime(elapsed, epoch.plusMillis(elapsed), 10800)
                }
        }

    @After fun close() =
        runBlocking {
            scope.coroutineContext.job.cancelAndJoin()
            database.close()
        }

    @Test fun fixedPageInspectionAndJumpDoNotAddPagesToPace() =
        runBlocking {
            tracking.prepare(book)
            tracking.navigation(500, true)
            tracking.accept(ReaderEvent.Visibility(book, position, true))
            elapsed = 40_000
            val inspected = position.copy(position = 36)
            tracking.accept(ReaderEvent.Inspect(book, inspected))
            val target = position.copy(position = 200)
            tracking.accept(ReaderEvent.Location(book, target))
            elapsed = 70_000
            val next = target.copy(position = 201)
            tracking.accept(ReaderEvent.PageTurn(book, next))
            tracking.accept(ReaderEvent.Visibility(book, next, false))
            tracking.prepare(other)
            val session = reads.get(book).sessions.single()
            assertEquals(70L, session.activeSeconds)
            assertEquals(1, session.pagesTurned)
            assertEquals(1, session.manualPositionDelta)
        }

    @Test fun idleWakeResumesWithoutCountingIdleTimeOrTurningAPage() =
        runBlocking {
            settings.update { it.copy(reflowableIdleMinutes = 1) }
            tracking.prepare(book)
            tracking.accept(ReaderEvent.Visibility(book, position, true))
            withTimeout(5_000) { tracking.state.first { it.active } }
            elapsed = 40_000
            tracking.accept(ReaderEvent.PageTurn(book, position))
            elapsed = 105_000
            withTimeout(5_000) { tracking.state.first { !it.active } }
            assertTrue(tracking.state.value.idle)
            tracking.accept(ReaderEvent.Resume(book, position))
            withTimeout(5_000) { tracking.state.first { it.active } }
            assertFalse(tracking.state.value.idle)
            elapsed = 145_000
            tracking.accept(ReaderEvent.Visibility(book, position, false))
            tracking.prepare(other)
            val saved = reads.get(book).sessions
            assertEquals(2, saved.size)
            assertEquals(80L, saved.sumOf { it.activeSeconds })
            assertEquals(1, saved.sumOf { it.pagesTurned })
        }

    @Test fun automaticMotionDoesNotKeepTheSessionAliveOrTrainTheNextManualPage() =
        runBlocking {
            settings.update { it.copy(reflowableIdleMinutes = 1) }
            tracking.prepare(book)
            tracking.accept(ReaderEvent.Visibility(book, position, true))
            elapsed = 40_000
            tracking.accept(ReaderEvent.AutoLocation(book, position))
            elapsed = 50_000
            tracking.accept(ReaderEvent.ScrollStep(book, position))
            elapsed = 90_000
            tracking.accept(ReaderEvent.ScrollStep(book, position))
            tracking.accept(ReaderEvent.Visibility(book, position, false))
            tracking.prepare(other)
            val sessions = reads.get(book).sessions
            assertEquals(50L, sessions.single { it.pagesTurned == 0 }.activeSeconds)
            assertEquals(40L, sessions.single { it.pagesTurned == 2 }.activeSeconds)
            tracking.accept(ReaderEvent.Visibility(other, position, true))
            elapsed = 155_000
            tracking.accept(ReaderEvent.AutoLocation(other, position))
            withTimeout(5_000) { tracking.state.first { it.idle } }
            tracking.prepare(book)
            assertEquals(0L, reads.get(other).activeSeconds)
        }

    @Test fun listeningKeepsTheSessionAlivePastTheTimeoutWithoutTrainingPace() =
        runBlocking {
            settings.update { it.copy(reflowableIdleMinutes = 1) }
            tracking.prepare(book)
            tracking.accept(ReaderEvent.Visibility(book, position, true))
            elapsed = 40_000
            val turned = position.copy(position = 21)
            tracking.accept(ReaderEvent.PageTurn(book, turned))
            tracking.listening(book, true)
            elapsed = 200_000
            val spoken = position.copy(position = 30)
            tracking.accept(ReaderEvent.AutoLocation(book, spoken))
            // Let a real tick observe the elapsed timeout while the voice is still speaking.
            delay(TICK_WAIT_MILLIS)
            val settled = CompletableDeferred<Unit>()
            tracking.afterPending { settled.complete(Unit) }
            withTimeout(5_000) { settled.await() }
            assertTrue(tracking.state.value.active)
            assertFalse(tracking.state.value.idle)
            tracking.listening(book, false)
            elapsed = 230_000
            tracking.accept(ReaderEvent.Visibility(book, spoken, false))
            tracking.prepare(other)
            val sessions = reads.get(book).sessions
            val manual = sessions.single { it.pagesTurned > 0 }
            assertEquals(40L, manual.activeSeconds)
            assertEquals(1, manual.pagesTurned)
            assertEquals(1, manual.manualPositionDelta)
            val heard = sessions.single { it.pagesTurned == 0 }
            assertEquals(190L, heard.activeSeconds)
            assertEquals(0, heard.manualPositionDelta)
            tracking.accept(ReaderEvent.Visibility(other, position, true))
            tracking.listening(other, true)
            elapsed = 400_000
            tracking.listening(other, false)
            elapsed = 470_000
            withTimeout(5_000) { tracking.state.first { it.idle } }
            tracking.prepare(book)
            assertEquals(170L, reads.get(other).activeSeconds)
        }

    @Test fun explicitSeekDoesNotTrainManualSpeedAcrossSkippedChapters() =
        runBlocking {
            tracking.prepare(book)
            tracking.accept(ReaderEvent.Visibility(book, position, true))
            val next = position.copy(position = 21)
            elapsed = 40_000
            tracking.accept(ReaderEvent.ScrollStep(book, next))
            tracking.accept(ReaderEvent.Jump(book, next))
            val destination = position.copy(position = 200)
            tracking.accept(ReaderEvent.Location(book, destination))
            elapsed = 41_000
            tracking.accept(ReaderEvent.ScrollStep(book, destination.copy(position = 201)))
            elapsed = 90_000
            tracking.accept(ReaderEvent.Visibility(book, destination.copy(position = 201), false))
            tracking.prepare(other)
            val manual = reads.get(book).sessions.filter { it.pagesTurned > 0 }
            assertEquals(2, manual.size)
            assertEquals(listOf(1, 1), manual.map { it.endPosition!! - it.startPosition!! })
        }

    @Test fun firstGestureAfterSeekDoesNotMeasureAnUnacknowledgedDestination() =
        runBlocking {
            tracking.prepare(book)
            tracking.accept(ReaderEvent.Visibility(book, position, true))
            tracking.accept(ReaderEvent.Jump(book, position))
            tracking.accept(ReaderEvent.Visibility(book, position, false))
            tracking.accept(ReaderEvent.Visibility(book, position, true))
            val destination = position.copy(position = 700)
            tracking.accept(ReaderEvent.PageTurn(book, destination))
            elapsed = 40_000
            tracking.accept(ReaderEvent.PageTurn(book, destination.copy(position = 701)))
            tracking.accept(ReaderEvent.Visibility(book, destination, false))
            tracking.prepare(other)
            val saved = reads.get(book).sessions.single()
            assertEquals(1, saved.manualPositionDelta)
        }

    @Test fun wakeAfterReaderHiddenCannotRestartTracking() =
        runBlocking {
            tracking.prepare(book)
            tracking.accept(ReaderEvent.Visibility(book, position, true))
            tracking.accept(ReaderEvent.Visibility(book, position, false))
            tracking.accept(ReaderEvent.Resume(book, position))
            elapsed = 60_000
            tracking.prepare(other)
            assertFalse(tracking.state.value.idle)
            assertTrue(reads.get(book).sessions.isEmpty())
        }

    @Test fun queuedReadingAndFinalVisibilityAreNeverDroppedUnderBurstLoad() =
        runBlocking {
            tracking.prepare(book)
            tracking.accept(ReaderEvent.Visibility(book, position, true))
            elapsed = 60_000
            repeat(200) { tracking.accept(ReaderEvent.PageTurn(book, position)) }
            tracking.accept(ReaderEvent.Visibility(book, position, false))
            tracking.prepare(other)
            val saved = reads.get(book).sessions.single()
            assertEquals(60L, saved.activeSeconds)
            assertEquals(200, saved.pagesTurned)
            assertTrue(saved.finalized)
        }

    @Test fun staleBookEventsCannotStopNewBooksSession() =
        runBlocking {
            tracking.prepare(book)
            tracking.accept(ReaderEvent.Visibility(book, position, true))
            elapsed = 60_000
            tracking.prepare(other)
            tracking.accept(ReaderEvent.Visibility(other, position, true))
            tracking.accept(ReaderEvent.Visibility(book, position, false))
            tracking.accept(ReaderEvent.PageTurn(book, position))
            elapsed = 120_000
            tracking.accept(ReaderEvent.Visibility(other, position, false))
            tracking.prepare(book)
            assertEquals(
                60L,
                reads
                    .get(other)
                    .sessions
                    .single()
                    .activeSeconds,
            )
            assertEquals(
                0,
                reads
                    .get(other)
                    .sessions
                    .single()
                    .pagesTurned,
            )
        }

    @Test fun finishedChoiceBlocksAllTimeUntilBrowsingIsChosen() =
        runBlocking {
            reads.setState(book, BookState.FINISHED, epoch)
            tracking.prepare(book)
            tracking.accept(ReaderEvent.Visibility(book, position, true))
            elapsed = 60_000
            tracking.accept(ReaderEvent.PageTurn(book, position))
            tracking.choose(ReaderOpenChoice.BROWSING)
            tracking.accept(ReaderEvent.Visibility(book, position, true))
            elapsed = 120_000
            tracking.accept(ReaderEvent.Visibility(book, position, false))
            tracking.prepare(other)
            val snapshot = reads.get(book)
            assertEquals(BookState.FINISHED, snapshot.state)
            assertEquals(60L, snapshot.sessions.single().activeSeconds)
            assertTrue(snapshot.sessions.single().browsing)
            assertEquals(0L, snapshot.activeSeconds)
        }

    @Test fun lastPageDwellingQualifiesAndPromptClaimSurvivesReopening() =
        runBlocking {
            tracking.prepare(book)
            val end = ReadingPosition("end", 0.99, 100)
            tracking.accept(ReaderEvent.Visibility(book, end, true))
            elapsed = 60_000
            tracking.accept(ReaderEvent.Location(book, end))
            withTimeout(5_000) { tracking.state.first { it.finishPrompt } }
            assertEquals(60L, reads.get(book).activeSeconds)
            assertEquals(BookState.READING, reads.get(book).state)
            assertTrue(reads.get(book).latest!!.finishPromptShown)
            tracking.dismissFinishPrompt()
            tracking.prepare(book)
            tracking.accept(ReaderEvent.Visibility(book, end, true))
            withTimeout(5_000) { tracking.state.first { it.active } }
            assertFalse(tracking.state.value.finishPrompt)
        }

    @Test fun deletedReadThroughCannotBlockAnotherBooksSessionOrBeResurrected() =
        runBlocking {
            val read = reads.setState(book, BookState.READING, epoch)!!
            tracking.prepare(book)
            tracking.accept(ReaderEvent.Visibility(book, position, true))
            reads.delete(read.id)
            elapsed = 60_000
            tracking.accept(ReaderEvent.PageTurn(book, position))
            tracking.accept(ReaderEvent.Visibility(book, position, false))
            tracking.prepare(other)
            tracking.accept(ReaderEvent.Visibility(other, position, true))
            elapsed = 120_000
            tracking.accept(ReaderEvent.Visibility(other, position, false))
            assertEquals(other, tracking.finish())
            assertTrue(reads.get(book).readThroughs.isEmpty())
            assertTrue(reads.get(book).sessions.isEmpty())
            assertEquals(60L, reads.get(other).activeSeconds)
        }

    @Test fun forgottenBookCannotBlockAnotherBooksSession() =
        runBlocking {
            tracking.prepare(book)
            tracking.accept(ReaderEvent.Visibility(book, position, true))
            database.bookDao().forget(book)
            elapsed = 60_000
            tracking.accept(ReaderEvent.PageTurn(book, position))
            tracking.accept(ReaderEvent.Visibility(book, position, false))
            tracking.prepare(other)
            tracking.accept(ReaderEvent.Visibility(other, position, true))
            elapsed = 120_000
            tracking.accept(ReaderEvent.Visibility(other, position, false))
            assertEquals(other, tracking.finish())
            assertEquals(60L, reads.get(other).activeSeconds)
        }

    @Test fun pausedLastPageResumesOnQualificationAndPromptsExactlyOnce() =
        runBlocking {
            val read = reads.setState(book, BookState.PAUSED, epoch)!!
            tracking.prepare(book)
            val end = ReadingPosition("end", 0.99, 100)
            tracking.accept(ReaderEvent.Visibility(book, end, true))
            elapsed = 60_000
            tracking.accept(ReaderEvent.Location(book, end))
            withTimeout(5_000) { tracking.state.first { it.finishPrompt } }
            assertEquals(BookState.READING, reads.get(book).state)
            assertEquals(read.id, reads.get(book).latest!!.id)
            assertTrue(reads.get(book).latest!!.finishPromptShown)
            tracking.dismissFinishPrompt()
            tracking.prepare(book)
            tracking.accept(ReaderEvent.Visibility(book, end, true))
            withTimeout(5_000) { tracking.state.first { it.active } }
            assertFalse(tracking.state.value.finishPrompt)
        }

    @Test fun finishPromptWaitsForTheConfiguredMinimum() =
        runBlocking {
            settings.update { it.copy(minimumSessionSeconds = 20) }
            tracking.prepare(book)
            val end = ReadingPosition("end", 0.99, 100)
            tracking.accept(ReaderEvent.Visibility(book, end, true))
            elapsed = 19_000
            tracking.accept(ReaderEvent.Location(book, end))
            tracking.navigation(100, false)
            elapsed = 20_000
            tracking.accept(ReaderEvent.Location(book, end))
            withTimeout(5_000) { tracking.state.first { it.finishPrompt } }
            assertEquals(20L, reads.get(book).activeSeconds)
        }
}

private const val TICK_WAIT_MILLIS = 1_500L
