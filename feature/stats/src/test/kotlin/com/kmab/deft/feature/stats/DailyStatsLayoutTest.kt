package com.kmab.deft.feature.stats

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.kmab.deft.core.designsystem.DeftTheme
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.tracking.DailyBook
import com.kmab.deft.tracking.ReadingDay
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h852dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DailyStatsLayoutTest {
    @get:Rule val compose = createComposeRule()

    @After fun resetFontScale() = RuntimeEnvironment.setFontScale(1f)

    @Test fun portraitPlacesBooksBelowTotals() {
        render(false)
        val books = compose.onNodeWithText("Books read").fetchSemanticsNode().boundsInRoot
        val counters = compose.onNodeWithText("Sessions").fetchSemanticsNode().boundsInRoot
        assertTrue(books.top >= counters.bottom)
    }

    @Test
    @Config(qualifiers = "w852dp-h393dp-land-mdpi")
    fun landscapeKeepsTheBookListBesideTheDayControls() {
        RuntimeEnvironment.setFontScale(1.3f)
        render(true)
        val books = compose.onNodeWithText("Books read").fetchSemanticsNode().boundsInRoot
        val next = compose.onNodeWithContentDescription("Next day").fetchSemanticsNode().boundsInRoot
        assertTrue(books.left >= next.right)
    }

    private fun render(wide: Boolean) {
        val today = LocalDate.of(2026, 12, 1)
        val details =
            ReadingDay(
                listOf(
                    DailyBook("A Wizard of Earthsea", 3600, 24, 1),
                    DailyBook("The Tombs of Atuan", 900, 6, 0),
                ),
                sessions = 3,
                hours = mapOf(8 to 3600L, 18 to 900L),
            )
        compose.setContent {
            DeftTheme(darkTheme = !wide) {
                Surface(Modifier.fillMaxSize(), color = LocalDeftColors.current.surface) {
                    DailyStatsBody(today.minusDays(1), today, details, {}, {})
                }
            }
        }
        val orientation = if (wide) "landscape" else "portrait"
        compose.onNodeWithTag("day_statistics").captureRoboImage(
            "build/reports/screenshots/day-$orientation.png",
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
        )
    }
}
