package com.kmab.deft

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SmokeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun opensMatchingAndExportsFromSettingsWithoutStartingALookup() {
        compose.onNodeWithTag("books_screen").assertIsDisplayed()
        compose.onNodeWithContentDescription("more options").performClick()
        compose.onNodeWithText("settings").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("matching").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        try {
            compose.waitUntil(10_000) { compose.onNodeWithText("Open Library").isDisplayed() }
        } catch (timeout: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError(compose.onAllNodes(isRoot()).printToString(), timeout)
        }
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("backup & export").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("backup & export").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        val export = compose.onNodeWithText("Export CSV or Reading Profile", ignoreCase = true)
        compose.waitUntil(10_000) {
            compose
                .onAllNodesWithText(
                    "Export CSV or Reading Profile",
                    ignoreCase = true,
                ).fetchSemanticsNodes()
                .isNotEmpty()
        }
        export.performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Reading Profile").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Reading Profile").assertIsDisplayed()
        val notes = compose.onNodeWithText("personal notes")
        notes.performScrollTo().assertIsOff().performSemanticsAction(SemanticsActions.OnClick)
        notes.assertIsOn()
        compose.onNodeWithText("quoted passages").performScrollTo().assertIsOff()
    }

    @Test fun launchesFiveWorkingDestinations() {
        // The first frame waits for the saved theme, which is read off the main thread.
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("books_screen").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("books_screen").assertIsDisplayed() }.isSuccess }
        compose.onNodeWithText("categories").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("new category").fetchSemanticsNodes().size == 1 }
        compose.onNodeWithText("new category").assertIsDisplayed()
        // Startup scanning can post a notice over the bottom tabs on this small test display.
        if (compose.onAllNodesWithContentDescription("dismiss notice").fetchSemanticsNodes().isNotEmpty()) {
            compose.onNodeWithContentDescription("dismiss notice").performClick()
        }
        compose.onNodeWithText("authors").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("find authors").fetchSemanticsNodes().size == 1 }
        compose.onNodeWithText("find authors").assertIsDisplayed()
        compose.onNodeWithText("notes").performClick()
        compose.onNodeWithText("search notes").assertIsDisplayed()
        compose.onNodeWithText("books").performClick()
        compose.onNodeWithTag("books_screen").assertIsDisplayed()
        compose.onNodeWithTag("main_pages").performTouchInput { swipeLeft() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("new category").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("main_pages").performTouchInput { swipeLeft() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("find authors").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("main_pages").performTouchInput { swipeLeft() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("search notes").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("main_pages").performTouchInput { swipeLeft() }
        compose.onNodeWithTag("stats_screen").assertIsDisplayed()
        compose.onNodeWithTag("main_pages").performTouchInput { swipeRight() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("search notes").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("main_pages").performTouchInput { swipeRight() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("find authors").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("main_pages").performTouchInput { swipeRight() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("new category").fetchSemanticsNodes().isNotEmpty() }
    }
}
