package com.kmab.deft.feature.stats

import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.kmab.deft.core.designsystem.DeftTheme
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.ReadThrough
import com.kmab.deft.core.model.ReadThroughOutcome
import com.kmab.deft.core.model.ReadingSession
import com.kmab.deft.core.model.TrackingPreferences
import com.kmab.deft.tracking.StatsBook
import com.kmab.deft.tracking.StatsHistory
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.LocalDate

@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h852dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StatsScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @After fun resetFontScale() = RuntimeEnvironment.setFontScale(1f)

    @Test fun inkPhone() = render(true, 1f, "ink")

    @Test
    @Config(qualifiers = "w852dp-h393dp-land-420dpi")
    fun paperLandscape() = render(false, 1.5f, "paper-landscape")

    private fun render(
        dark: Boolean,
        scale: Float,
        name: String,
    ) {
        RuntimeEnvironment.setFontScale(scale)
        val starts = listOf("2026-11-09T10:00:00Z", "2026-11-20T17:20:00Z", "2026-11-30T21:10:00Z")
        val durations = listOf(6300L, 1200L, 2100L)
        val sessions =
            starts.mapIndexed { index, date ->
                val time = Instant.parse(date)
                val duration = durations[index]
                ReadingSession(
                    index.toString(),
                    1,
                    1,
                    time,
                    time.plusSeconds(duration),
                    duration,
                    pagesTurned = 15,
                    finalized = true,
                    manualPositionDelta = 15,
                )
            }
        val authors = listOf("Ursula K. Le Guin")
        val book = StatsBook(1, "A Wizard of Earthsea", authors, BookFormat.EPUB, 180, 1.0, 4.5, null)
        val history =
            StatsHistory(
                listOf(book),
                listOf(
                    ReadThrough(1, 1, sessions.first().startedAt, sessions.last().endedAt, ReadThroughOutcome.FINISHED),
                ),
                sessions,
            )
        compose.setContent {
            DeftTheme(darkTheme = dark) {
                Surface(color = LocalDeftColors.current.bg) {
                    StatsContent(history, TrackingPreferences(), LocalDate.of(2026, 11, 30)) {}
                }
            }
        }
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Reading calendar").fetchSemanticsNodes().isNotEmpty() }
        val options = RoborazziOptions(taskType = RoborazziTaskType.Record)
        compose.onRoot().captureRoboImage("build/reports/screenshots/stats-$name.png", roborazziOptions = options)
        compose.onNodeWithContentDescription("Highlight current streak").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Highlight time read").assertExists()
        compose.onNodeWithText("Finished · A Wizard of Earthsea").performScrollTo()
        compose.onRoot().captureRoboImage("build/reports/screenshots/calendar-$name.png", roborazziOptions = options)
        compose.onNodeWithContentDescription("21:00, 35m").performScrollTo()
        compose.onRoot().captureRoboImage("build/reports/screenshots/patterns-$name.png", roborazziOptions = options)
        compose.onNodeWithText("year in review").performScrollTo().performClick()
        compose.waitUntil(15_000) { compose.onAllNodesWithText("The reading year").fetchSemanticsNodes().isNotEmpty() }
        compose
            .onNodeWithTag(
                "year_review",
            ).captureRoboImage("build/reports/screenshots/year-$name.png", roborazziOptions = options)
    }
}
