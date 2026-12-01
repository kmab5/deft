package com.kmab.deft.feature.reader

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.kmab.deft.core.model.ReaderThemes
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h852dp-mdpi")
class ReaderPlaybackButtonTest {
    @get:Rule val compose = createComposeRule()

    @Test fun pauseFadesOnThePageAndReturnsAboveTheSeekPanel() {
        val chrome = mutableStateOf(false)
        val active = mutableStateOf(true)
        compose.setContent {
            ReaderTheme(ReaderThemes.builtIn.first()) {
                ReaderChrome(
                    chrome.value,
                    ReaderChromeState("Book", 0.5f, "Chapter", emptyList(), false, true, true),
                    {},
                    {},
                    {},
                    {},
                    {},
                    {},
                ) {
                    ReaderPlaybackButton(true, chrome.value, true, active.value) { active.value = false }
                }
            }
        }

        val pause = compose.onNodeWithContentDescription("Pause auto-scroll")
        val readingY = pause.fetchSemanticsNode().boundsInRoot.top
        compose.mainClock.advanceTimeBy(6_000)
        pause.assertDoesNotExist()
        compose.runOnIdle { chrome.value = true }
        val docked = pause.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val back = compose.onNodeWithText("go back to where I was").fetchSemanticsNode().boundsInRoot
        assertTrue(docked.top < readingY)
        assertTrue(docked.bottom <= back.top)
        compose.mainClock.advanceTimeBy(6_000)
        pause.performClick()
        compose.runOnIdle { chrome.value = false }
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithContentDescription("Start auto-scroll").assertIsDisplayed()
    }

    @Test fun pauseRespectsExtendedAccessibilityControlTimeout() {
        val accessibility =
            object : AccessibilityManager {
                override fun calculateRecommendedTimeoutMillis(
                    originalTimeoutMillis: Long,
                    containsIcons: Boolean,
                    containsText: Boolean,
                    containsControls: Boolean,
                ) = 12_000L
            }
        compose.setContent {
            CompositionLocalProvider(LocalAccessibilityManager provides accessibility) {
                ReaderPlaybackButton(true, false, false, true) {}
            }
        }
        val pause = compose.onNodeWithContentDescription("Pause automatic page turns")
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(6_000)
        pause.assertIsDisplayed()
        compose.mainClock.advanceTimeBy(7_000)
        pause.assertDoesNotExist()
    }
}
