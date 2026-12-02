package com.kmab.deft.feature.stats

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import com.kmab.deft.core.designsystem.DeftTheme
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.ReadingSession
import com.kmab.deft.core.model.StatGroup
import com.kmab.deft.core.model.TrackingPreferences
import com.kmab.deft.tracking.DailyBook
import com.kmab.deft.tracking.ReadingDay
import com.kmab.deft.tracking.StatsBook
import com.kmab.deft.tracking.StatsHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StatsControlsTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.of(2026, 11, 30)

    @Test fun emptyHistoryStillOffersYearReviewAndGoalSettings() {
        var openedGoals = false
        compose.setContent {
            DeftTheme {
                StatsContent(
                    StatsHistory(emptyList(), emptyList(), emptyList()),
                    TrackingPreferences(celebrations = false),
                    today,
                ) { openedGoals = true }
            }
        }
        awaitText("no sessions yet.")
        compose.onNodeWithText("edit goals").performScrollTo().performClick()
        assertEquals(true, openedGoals)
        compose.onNodeWithText("year in review").performScrollTo().performClick()
        compose.onNodeWithText("2026").assertExists()
        compose.onNodeWithContentDescription("previous year").performClick()
        compose.onNodeWithText("2025").assertExists()
    }

    @Test fun yearlyRangeCanSwitchBetweenCalendarAndFullYearGrid() {
        compose.setContent {
            DeftTheme {
                StatsContent(StatsHistory(emptyList(), emptyList(), emptyList()), TrackingPreferences(), today) {}
            }
        }
        awaitText("no sessions yet.")
        val compact = "Show compact year calendar"
        val expand = "Show expanded month calendar"
        compose.onNodeWithContentDescription(compact).assertDoesNotExist()
        compose.onNodeWithContentDescription("change date range").performClick()
        compose.onNodeWithText("This year").performClick()
        compose.waitUntil(
            10_000,
        ) { compose.onAllNodesWithContentDescription(compact).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription(compact).performScrollTo().performClick()
        compose.onNodeWithContentDescription(expand).performScrollTo().performClick()
        compose.onNodeWithContentDescription("next month").assertExists()
    }

    @Test fun annualCalendarScrollsToLeapDayAndBothEndsOfYear() {
        val leap = LocalDate.of(2024, 2, 29)
        var opened: LocalDate? = null
        compose.setContent {
            DeftTheme {
                AnnualReadingCalendar(
                    LocalDate.of(2024, 12, 31),
                    mapOf(leap to ReadingDay(listOf(DailyBook("Earthsea", 60L, 1, 1)), 1)),
                ) { opened = it }
            }
        }
        val weeks = compose.onNode(hasScrollToIndexAction())
        weeks.performScrollToIndex(0)
        compose.onNodeWithContentDescription("2024-01-01, 0m").assertExists()
        weeks.performScrollToIndex(8)
        compose.onNodeWithContentDescription("2024-02-29, 1m, 1 finished").performClick()
        compose.onNodeWithText("Finished · Earthsea").performClick()
        assertEquals(leap, opened)
        weeks.performScrollToIndex(52)
        compose.onNodeWithContentDescription("2024-12-31, 0m").assertExists()
    }

    @Test fun switchingToAllTimeIncludesPreviousYears() {
        val instant = Instant.parse("2025-06-09T10:00:00Z")
        val history =
            StatsHistory(
                listOf(StatsBook(1, "Earthsea", listOf("Le Guin"), BookFormat.EPUB, 180, 0.5, 4.5, null)),
                emptyList(),
                listOf(ReadingSession("a", 1, null, instant, instant.plusSeconds(120), 120, finalized = true)),
            )
        compose.setContent {
            DeftTheme { StatsContent(history, TrackingPreferences(dailyMinutesGoal = 10), today) {} }
        }
        awaitText("no reading in this range.")
        compose.onNodeWithContentDescription("change date range").performClick()
        compose.onNodeWithText("All time").performClick()
        awaitText("time read")
        compose.onNodeWithContentDescription("Highlight pages read").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Highlight time read").assertExists()
        compose.onNodeWithText("June 2025").performScrollTo().assertExists()
        compose.onNodeWithText("0 / 10 minutes today").performScrollTo().assertExists()
    }

    private fun awaitText(label: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun customRangeRequiresOrderedDates() {
        var selection: Pair<LocalDate, LocalDate>? = null
        compose.setContent {
            DeftTheme {
                CustomDates(today.minusDays(6), today, {}, { start, end -> selection = start to end })
            }
        }
        compose.onNodeWithContentDescription("choose start date").performClick()
        compose.onNodeWithText("choose date").performClick()
        compose.onNodeWithText("start date").performTextReplacement("2026-12-01")
        compose.onNodeWithText("apply").assertIsNotEnabled()
        compose.onNodeWithText("start date").performTextReplacement("2026-11-01")
        compose.onNodeWithText("apply").performClick()
        assertEquals(today.withDayOfMonth(1) to today, selection)
    }

    @Test fun resettingAllButRecordsKeepsPersonalBestsVisible() {
        val start = Instant.parse("2026-11-30T10:00:00Z")
        val resets =
            StatGroup.entries
                .filterNot { it == StatGroup.RECORDS }
                .associateWith { start.plusSeconds(180).toEpochMilli() }
        val history =
            StatsHistory(
                listOf(StatsBook(1, "Earthsea", emptyList(), BookFormat.EPUB, 100, 1.0, null, null)),
                emptyList(),
                listOf(ReadingSession("one", 1, null, start, start.plusSeconds(120), 120, finalized = true)),
            ).withResets(resets)
        compose.setContent { DeftTheme { StatsContent(history, TrackingPreferences(), today) {} } }
        awaitText("no reading in this range.")
        compose.onNodeWithText("Personal bests").performScrollTo().assertExists()
        compose.onNodeWithText("longest session").assertExists()
    }

    @Test fun calendarCellsExposeDatesAndRevealExactTime() {
        val day = ReadingDay(listOf(DailyBook("Earthsea", 7500L, 15, 1)), 2)
        var opened: LocalDate? = null
        compose.setContent {
            DeftTheme { ReadingCalendar(today.minusMonths(1), today, mapOf(today to day)) { opened = it } }
        }
        val cell = compose.onNodeWithContentDescription("2026-11-30, 2h 5m, 1 finished")
        compose.onNodeWithContentDescription("2026-11-29, 0m").performClick()
        awaitText("Sun, Nov 29")
        assertNull(opened)
        cell.performClick()
        awaitText("Finished · Earthsea")
        compose.onNodeWithText("2h 5m read · 2 sessions · 15 pages").assertExists()
        cell.performTouchInput { doubleClick() }
        assertEquals(today, opened)
        compose.onNodeWithContentDescription("next month").assertIsNotEnabled()
        compose.onNodeWithContentDescription("previous month").performClick()
        compose.onNodeWithText("October 2026").assertExists()
        compose.onNodeWithContentDescription("previous month").assertIsNotEnabled()
        compose.onNodeWithContentDescription("2026-10-30, 0m").performClick()
        awaitText("Fri, Oct 30")
        assertEquals(today, opened)
    }

    @Test fun todayOpensAnEmptyDayAndArrowsChangeItsDate() {
        compose.setContent {
            DeftTheme {
                StatsContent(
                    StatsHistory(emptyList(), emptyList(), emptyList()),
                    TrackingPreferences(),
                    today,
                ) {}
            }
        }
        compose.onNodeWithContentDescription("change date range").performClick()
        compose.onNodeWithText("Today").performClick()
        awaitText("No reading recorded on this day.")
        compose.onNodeWithContentDescription("Next day").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Previous day").performClick()
        compose.onNodeWithText("Nov 29, 2026").assertExists()
        compose.onNodeWithContentDescription("Close day statistics").performClick()
        compose.onNodeWithText("Day statistics").assertDoesNotExist()
    }

    @Test fun chartBarsRevealValues() {
        compose.setContent {
            DeftTheme { BarChart("formats", listOf(ChartBar("EPUB", 4, "4 books"))) }
        }
        compose.onNodeWithContentDescription("EPUB, 4 books").performClick()
        compose.onNodeWithText("100% of total").assertExists()
    }
}
