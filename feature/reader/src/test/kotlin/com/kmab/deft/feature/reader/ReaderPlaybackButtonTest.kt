package com.kmab.deft.feature.reader

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.kmab.deft.core.model.FixedFit
import com.kmab.deft.core.model.FixedPosition
import com.kmab.deft.core.model.FixedPreferences
import com.kmab.deft.core.model.ReaderThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test fun fixedReaderKeepsPlayAfterPausingWithTheGlobalShortcutDisabled() {
        val origin = FixedPosition()
        val prefs = FixedPreferences(true, FixedFit.WIDTH)
        val settings = FixedPlaybackSettings()
        val restoration = StateRestorationTester(compose)
        lateinit var ui: FixedReaderUi
        restoration.setContent {
            val window = LocalWindowInfo.current
            val focusedWindow =
                object : WindowInfo by window {
                    override val isWindowFocused = true
                }
            ui = rememberSaveable(saver = FixedReaderUi.saver(origin, prefs)) { FixedReaderUi(origin, prefs, null) }
            CompositionLocalProvider(LocalWindowInfo provides focusedWindow) {
                FixedPlaybackControl(ui, settings) { _, _ -> }
            }
        }
        val play = compose.onNodeWithContentDescription("Start auto-scroll")
        val pause = compose.onNodeWithContentDescription("Pause auto-scroll")
        compose.runOnIdle { ui.ready = true }
        play.assertDoesNotExist()
        compose.runOnIdle { ui.choosingSpeed = true }
        compose.onNodeWithText("Start scrolling").performClick()
        pause.performClick()
        compose.mainClock.advanceTimeBy(6_000)
        play.assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(settings.global.autoScrollSeconds, ui.playbackSeconds) }
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle {
            assertNull(ui.playbackSeconds)
            ui.ready = true
        }
        play.assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(settings.global.autoScrollSeconds, ui.playbackSeconds) }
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
