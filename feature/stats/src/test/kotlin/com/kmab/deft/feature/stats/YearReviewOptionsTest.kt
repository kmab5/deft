package com.kmab.deft.feature.stats

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.kmab.deft.core.designsystem.DeftTheme
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.ReadThrough
import com.kmab.deft.core.model.ReadThroughOutcome
import com.kmab.deft.core.model.ReadingSession
import com.kmab.deft.core.model.TrackingPreferences
import com.kmab.deft.core.model.YearReviewDetail
import com.kmab.deft.core.model.YearReviewMetric
import com.kmab.deft.core.model.YearReviewStyle
import com.kmab.deft.tracking.StatsBook
import com.kmab.deft.tracking.StatsHistory
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YearReviewOptionsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun savingAReviewChangesItsFeaturedMetricAndIncludedSections() {
        val start = Instant.parse("2026-01-04T15:00:00Z")
        val history =
            StatsHistory(
                listOf(StatsBook(1, "Earthsea", emptyList(), BookFormat.EPUB, 100, 0.1, null, null)),
                emptyList(),
                listOf(ReadingSession("a", 1, null, start, start.plusSeconds(120), 120, finalized = true)),
            )
        var saved: YearReviewStyle? = null
        compose.setContent {
            var preferences by remember { mutableStateOf(TrackingPreferences()) }
            DeftTheme {
                YearReviewScreen(history, preferences, 2026, {
                    saved = it
                    preferences = preferences.copy(yearReviewStyle = it)
                }) {}
            }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("The reading year").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Highlight pages read").performClick()
        compose.runOnIdle { assertEquals(YearReviewMetric.PAGES, saved?.featured) }
        compose.onNodeWithContentDescription("January,", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("January 2026").assertExists()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithContentDescription("Customize year in review").performClick()
        compose.onNode(hasText("Compact mode") and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(true, saved?.compact) }
        compose.onNode(hasText("Compact mode") and hasClickAction()).performClick()
        compose.onNode(hasText("Time read") and hasClickAction()).performClick()
        compose.onNode(hasText("Reading calendar") and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasText("Books and authors") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithText("Done").performClick()
        compose.runOnIdle {
            assertEquals(
                YearReviewStyle(
                    YearReviewMetric.PAGES,
                    books = false,
                    hiddenMetrics = setOf(YearReviewMetric.TIME),
                    hiddenDetails = setOf(YearReviewDetail.CALENDAR),
                ),
                saved,
            )
        }
        compose.onNodeWithContentDescription("Highlight time read").assertDoesNotExist()
        compose.onNodeWithText("Reading calendar").assertDoesNotExist()
        compose.onNodeWithText("Books and authors").assertDoesNotExist()
        compose.onNodeWithText("Reading rhythm").assertExists()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w360dp-h640dp-mdpi")
    fun compactReviewFitsAllRankingsAndHighlightsOnAPhone() {
        val start = Instant.parse("2026-01-04T15:00:00Z")
        val books =
            (1L..5L).map { id ->
                StatsBook(id, "Book $id", listOf("Ursula Le Guin"), BookFormat.EPUB, 160, 1.0, 4.5, null)
            }
        val reads = books.map { ReadThrough(it.id, it.id, start, start.plusSeconds(120), ReadThroughOutcome.FINISHED) }
        val session = ReadingSession("a", 1, null, start, start.plusSeconds(120), 120, finalized = true)
        val history = StatsHistory(books, reads, listOf(session))
        val preferences = TrackingPreferences(yearReviewStyle = YearReviewStyle(compact = true))
        compose.setContent {
            DeftTheme { YearReviewScreen(history, preferences, 2026, {}) {} }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Book 5").fetchSemanticsNodes().isNotEmpty() }
        listOf("Longest book", "Most-read author", "Busiest month", "Favorite time of day", "Top rated").forEach {
            compose.onNodeWithText(it).assertExists()
        }
        val scroll =
            compose
                .onNode(
                    hasScrollAction(),
                ).fetchSemanticsNode()
                .config[SemanticsProperties.VerticalScrollAxisRange]
        assertEquals(0f, scroll.maxValue(), 0f)
    }
}
