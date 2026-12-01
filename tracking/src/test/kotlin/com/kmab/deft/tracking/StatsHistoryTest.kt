package com.kmab.deft.tracking

import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.BookState
import com.kmab.deft.core.model.ReadThrough
import com.kmab.deft.core.model.ReadThroughOutcome
import com.kmab.deft.core.model.ReadingSession
import com.kmab.deft.core.model.StatGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneOffset

class StatsHistoryTest {
    private val first = Instant.parse("2024-12-31T22:30:00Z")
    private val second = Instant.parse("2025-01-02T07:00:00Z")
    private val jan1 = LocalDate.parse("2025-01-01")
    private val jan2 = jan1.plusDays(1)
    private val manual =
        ReadingSession(
            "one",
            1,
            1,
            first,
            first.plusSeconds(7200),
            3600,
            pagesTurned = 8,
            manualPositionDelta = 60,
            startPosition = 1,
            endPosition = 61,
            zoneOffsetSeconds = 3600,
            finalized = true,
        )
    private val repeat =
        ReadingSession(
            "two",
            1,
            2,
            second,
            second.plusSeconds(1800),
            1800,
            pagesTurned = 3,
            manualPositionDelta = 15,
            startPosition = 100,
            endPosition = 115,
            zoneOffsetSeconds = -3600,
            finalized = true,
        )
    private val books =
        listOf(
            StatsBook(1, "Cloud", listOf("Tess"), BookFormat.EPUB, 150, 0.5, 4.5, null),
            StatsBook(2, "Rain", listOf("Abe"), BookFormat.PDF, 120, 0.25, null, null),
        )
    private val reads =
        listOf(
            ReadThrough(1, 1, first, manual.endedAt, ReadThroughOutcome.FINISHED),
            ReadThrough(2, 1, second, repeat.endedAt, ReadThroughOutcome.FINISHED),
            ReadThrough(3, 2, second, second, ReadThroughOutcome.ABANDONED),
        )
    private val history =
        StatsHistory(
            books,
            reads,
            listOf(
                manual,
                repeat,
                repeat.copy(id = "browse", browsing = true),
                repeat.copy(id = "checkpoint", finalized = false),
                repeat.copy(id = "short", activeSeconds = 1),
            ),
            ZoneOffset.UTC,
        )

    @Test fun resettingOneCounterPreservesOtherCountersAndTheOriginalHistory() {
        val cut = second.plusSeconds(3600).toEpochMilli()
        val changed = history.withResets(mapOf(StatGroup.PACE to cut))
        val totals = changed.summary(null, jan2)
        assertNull(totals.pagesPerHour)
        assertEquals(0, totals.pages)
        assertEquals(5400L, totals.activeSeconds)
        assertEquals(2, totals.finished)
        assertEquals(3, totals.currentStreak)
        assertEquals(history.summary(null, jan2).records, totals.records)
        assertNull(changed.book(1).pagesPerHour)
        assertEquals(history.sessions, changed.sessions)
        val reset = history.withResets(StatGroup.entries.associateWith { cut })
        assertEquals(0, reset.book(1).readCount)
        assertEquals(0L, reset.breakdown(setOf(1)).activeSeconds)
        assertEquals(0L, reset.yearInReview(2025).summary.activeSeconds)
        assertEquals(0, reset.goals(jan2, 5, 10).yearFinished)
        assertEquals(emptyMap<LocalDate, ReadingDay>(), reset.calendar(null, jan2))
        assertEquals(0, reset.summary(null, jan2).records.longestStreak)
        val partial = history.withResets(StatGroup.entries.associateWith { second.toEpochMilli() })
        assertEquals(1, partial.summary(null, jan2).finished)
        assertEquals(1800L, partial.book(1).activeSeconds)
    }

    @Test fun calendarAndRateRespectLocalMidnightOffsetsAndRange() {
        val stats = history.summary(jan1, jan2, 1)
        assertEquals(mapOf(jan1 to 2700L, jan2 to 1800L), stats.secondsByDate)
        assertEquals(mapOf(0 to 1800L, 1 to 900L, 6 to 1800L), stats.secondsByHour)
        assertEquals(mapOf(DayOfWeek.WEDNESDAY to 2700L, DayOfWeek.THURSDAY to 1800L), stats.secondsByWeekday)
        assertEquals(4500L, stats.activeSeconds)
        assertEquals(60, stats.pages)
        assertEquals(48.0, stats.pagesPerHour!!, 0.001)
        assertEquals(3, stats.currentStreak)
        assertEquals(0, history.summary(jan1, jan2.plusDays(2), 1).currentStreak)
        assertEquals(1, history.summary(jan1, jan2, 40).longestStreak)
    }

    @Test fun dailyDetailsShareLocalFinishDatesAndSplitReadingAcrossMidnight() {
        val calendar = history.calendar(jan1, jan2)
        val day = calendar.getValue(jan1)
        assertEquals("Cloud", day.books.single().title)
        assertEquals(1, day.books.single().finishes)
        assertEquals(1, day.sessions)
        assertEquals(2700L, day.seconds)
        assertEquals(45, day.pages)
        assertEquals(mapOf(0 to 1800L, 1 to 900L), day.hours)
        assertEquals(setOf(jan1, jan2), calendar.keys)
    }

    @Test fun finishesDistributionsAndRecordsUseReadThroughsAndUniqueBooks() {
        val stats = history.summary(null, jan2, 1)
        assertEquals(2, stats.finished)
        assertEquals(mapOf(jan1 to 1, jan2 to 1), stats.finishesByDate)
        assertEquals(1.0 / 3, stats.abandonedRate!!, 0.0001)
        assertEquals(mapOf("EPUB" to 1, "PDF" to 1), stats.formats)
        assertEquals(mapOf("100–299 pages" to 2), stats.lengths)
        assertEquals(mapOf(4.5 to 1), stats.ratings)
        assertEquals(PersonalRecords(3600, 2700, 150, 60.0, 3, 2), stats.records)
    }

    @Test fun bookEstimatesGroupsAndGoals() {
        assertEquals(BookStats(5400, 2, 2700, 50.0, 5400, 2), history.book(1))
        assertEquals(6480L, history.book(2).estimatedSecondsLeft)
        assertEquals(
            GroupStats(1, 2, 5400, 4.5, mapOf(BookState.FINISHED to 1, BookState.ABANDONED to 1)),
            history.breakdown(setOf(1, 2, 999)),
        )
        val goals = history.goals(jan2, 365, 30)
        assertEquals(0, goals.paceDifference)
        assertEquals(2, goals.yearFinished)
        assertEquals(1800L, goals.todaySeconds)
        val review = history.yearInReview(2025)
        assertEquals(2, review.summary.finished)
        assertEquals(listOf("Cloud"), review.topRated)
        assertEquals("Cloud", review.longestBook)
        assertEquals("Tess", review.mostReadAuthor)
        assertEquals(Month.JANUARY, review.busiestMonth)
        assertEquals(0, review.favoriteHour)
    }

    @Test fun recordComparisonRetainsEarlierHistoryAndExcludesTheFinishingVisit() {
        val baseline = history.beforeVisit(1, second, 2)
        assertEquals(3600L, baseline.book(1).activeSeconds)
        assertEquals(1, baseline.book(1).readCount)
        assertEquals(1, baseline.summary(null, jan2).records.mostBooksInMonth)
        assertEquals(2, history.summary(null, jan2).records.mostBooksInMonth)
    }

    @Test fun epubLengthUsesStablePositionsAndFastestFinishRequiresOneHundredPages() {
        val short = books.first().copy(pageCount = null, progression = 0.8)
        val sample =
            manual.copy(
                startPosition = 1,
                endPosition = 40,
                endProgression = 0.8,
                pagesTurned = 2,
                manualPositionDelta = 39,
            )
        val shortHistory = StatsHistory(listOf(short), reads.take(1), listOf(sample), ZoneOffset.UTC)
        val stats = shortHistory.summary(null, jan2)
        assertEquals(39, stats.pages)
        assertEquals(50, stats.records.longestBookPages)
        assertNull(stats.records.fastestPagesPerHour)
        assertEquals(923L, shortHistory.book(1).estimatedSecondsLeft)
        assertEquals(true, history.goals(jan2, null, 30).dailyGoalMet)
    }

    @Test fun finishUsesRecordedOffsetAndManualBacktrackingCountsTowardMeasuredTime() {
        val nearMidnight = Instant.parse("2025-01-01T01:00:00Z")
        val finish = reads.first().copy(endedAt = nearMidnight, endZoneOffsetSeconds = -14400)
        val backwards = manual.copy(id = "back", startPosition = 61, endPosition = 1, manualPositionDelta = -60)
        val sample = StatsHistory(books, listOf(finish), listOf(manual, backwards), ZoneOffset.UTC)
        assertEquals(mapOf(jan1.minusDays(1) to 1), sample.summary(null, jan2).finishesByDate)
        assertEquals(30.0, sample.overallPagesPerHour!!, 0.001)
        assertEquals(30.0, sample.summary(null, jan2).pagesPerHour!!, 0.001)
    }

    @Test fun legacySeekDistanceIsBoundedByRecordedManualTurnsWithoutLosingReadingTime() {
        val legacy = manual.copy(startPosition = 2, endPosition = 900, pagesTurned = 3, manualPositionDelta = null)
        val sample = StatsHistory(books, reads.take(1), listOf(legacy), ZoneOffset.UTC)
        val summary = sample.summary(null, jan2)
        assertEquals(3, summary.pages)
        assertEquals(3.0, summary.records.fastestPagesPerHour!!, 0.001)
        assertEquals(3.0, sample.book(1).pagesPerHour!!, 0.001)
        assertEquals(3600L, sample.book(1).activeSeconds)
    }

    @Test fun emptyAndUnmeasuredHistory() {
        val empty = StatsHistory(books, emptyList(), emptyList(), ZoneOffset.UTC)
        assertNull(empty.overallPagesPerHour)
        assertNull(empty.book(2).estimatedSecondsLeft)
        assertNull(empty.summary(null, jan2, 1).abandonedRate)
        assertEquals(emptyList<String>(), empty.yearInReview(2025).topRated)
        val automatic = manual.copy(id = "auto", pagesTurned = 0)
        assertEquals(
            60.0,
            StatsHistory(books, reads, listOf(manual, automatic), ZoneOffset.UTC).overallPagesPerHour!!,
            0.001,
        )
    }
}
