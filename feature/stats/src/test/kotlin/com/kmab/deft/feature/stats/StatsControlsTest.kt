package com.kmab.deft.feature.stats

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.kmab.deft.core.designsystem.DeftTheme
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.ReadingSession
import com.kmab.deft.core.model.TrackingPreferences
import com.kmab.deft.tracking.StatsBook
import com.kmab.deft.tracking.StatsHistory
import org.junit.Assert.assertEquals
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

    @Test fun calendarCellsExposeDatesAndRevealExactTime() {
        compose.setContent {
            DeftTheme { ReadingCalendar(today.minusMonths(1), today, mapOf(today to 7500L)) }
        }
        compose.onNodeWithContentDescription("2026-11-30, 2h 5m").performClick()
        compose.onNodeWithText("Mon, Nov 30 · 2h 5m").assertExists()
        compose.onNodeWithContentDescription("next month").assertIsNotEnabled()
        compose.onNodeWithContentDescription("previous month").performClick()
        compose.onNodeWithText("October 2026").assertExists()
        compose.onNodeWithContentDescription("previous month").assertIsNotEnabled()
        compose.onNodeWithContentDescription("2026-10-30, 0m").performClick()
        compose.onNodeWithText("Fri, Oct 30 · 0m").assertExists()
    }

    @Test fun chartBarsRevealValues() {
        compose.setContent {
            DeftTheme { BarChart("formats", listOf(ChartBar("EPUB", 4, "4 books"))) }
        }
        compose.onNodeWithContentDescription("EPUB, 4 books").performClick()
        compose.onNodeWithText("100% of total").assertExists()
    }
}
