package com.kmab.deft.feature.reader

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderPagedPlaybackTest {
    @Test fun eachRenderedPageGetsItsOwnIntervalIncludingTheFirstPageOfANewChapter() =
        runTest {
            val pager = ReaderPagedPlayback(mapOf("first" to 8, "second" to 1))
            val times = mutableListOf<Long>()
            pager.changed("first", 3, 4)
            val job =
                launch {
                    pager.play(AutoScrollPace(1.0, measured = true)) {
                        times.add(testScheduler.currentTime)
                        times.size < 2
                    }
                }
            advanceTimeBy(2_500)
            assertEquals(listOf(2_000L), times)
            pager.changed("second", 0, 1)
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(listOf(2_000L, 3_500L), times)
            assertTrue(job.isCompleted)
        }

    @Test fun cancellationDuringAPageIntervalPreventsTheNextTurn() =
        runTest {
            val pager = ReaderPagedPlayback(emptyMap())
            var turns = 0
            pager.changed("chapter", 0, 5)
            val job =
                launch {
                    pager.play(AutoScrollPace(1.0)) {
                        turns++
                        true
                    }
                }
            advanceTimeBy(500)
            job.cancel()
            advanceTimeBy(5_000)
            assertEquals(0, turns)
        }
}
