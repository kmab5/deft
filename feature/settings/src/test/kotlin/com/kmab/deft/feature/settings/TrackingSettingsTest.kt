package com.kmab.deft.feature.settings

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.kmab.deft.core.designsystem.DeftTheme
import com.kmab.deft.core.model.StatGroup
import com.kmab.deft.core.model.TrackingPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h852dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalRoborazziApi::class)
class TrackingSettingsTest {
    @get:Rule val compose = createComposeRule()

    @After fun resetScale() = RuntimeEnvironment.setFontScale(1f)

    @Test fun resetRequiresExplicitSelectionAndConfirmation() {
        var received = emptySet<StatGroup>()
        compose.setContent {
            DeftTheme {
                TrackingSettingsContent(TrackingPreferences(), {}, {}, { groups ->
                    received = groups
                    true
                })
            }
        }
        compose.onNodeWithText("Reset statistics").performScrollTo().performClick()
        compose.onNodeWithText("Select all").performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertTrue(received.isEmpty())
        compose.onNodeWithText("Reset statistics").performScrollTo().performClick()
        compose.onNodeWithText("Reading streaks").performClick()
        compose.onNodeWithText("Reset selected").performClick()
        compose.runOnIdle { assertEquals(setOf(StatGroup.STREAKS), received) }
    }

    @Test fun validatesWholeMinutesAndCanTurnIdleOff() {
        val preferences = mutableStateOf(TrackingPreferences())
        compose.setContent {
            DeftTheme {
                TrackingSettingsContent(preferences.value, {}, {
                    preferences.value =
                        it(preferences.value)
                })
            }
        }
        compose
            .onNodeWithContentDescription(
                "reflowable books · minutes",
            ).performScrollTo()
            .performTextReplacement("61")
        compose.onNodeWithContentDescription("apply reflowable books").performScrollTo().performClick()
        assertEquals(5, preferences.value.reflowableIdleMinutes)
        compose.onNodeWithText("Enter a whole number from 1 to 60.").assertExists()
        compose.onNodeWithContentDescription("reflowable books · minutes").performTextReplacement("1")
        compose.onNodeWithContentDescription("apply reflowable books").performClick()
        assertEquals(1, preferences.value.reflowableIdleMinutes)
        compose.onNodeWithContentDescription("reflowable books").performScrollTo().performClick()
        assertEquals(null, preferences.value.reflowableIdleMinutes)
    }

    @Test fun largeTextTrackingSettingsRemainScrollable() {
        RuntimeEnvironment.setFontScale(1.5f)
        compose.setContent { DeftTheme(darkTheme = true) { TrackingSettingsContent(TrackingPreferences(), {}, {}) } }
        compose.onNodeWithText("minimum session · 30 seconds").performScrollTo().assertExists()
        capture("tracking-settings-ink-large")
        val field = compose.onNodeWithContentDescription("minimum session · seconds")
        val apply = compose.onNodeWithContentDescription("apply minimum session")
        field.performScrollTo()
        val fieldBounds = field.fetchSemanticsNode().boundsInRoot
        val applyBounds = apply.fetchSemanticsNode().boundsInRoot
        assertTrue("Apply stays beside the field", applyBounds.left >= fieldBounds.right)
        assertTrue("Apply vertically overlaps the field", applyBounds.top < fieldBounds.bottom)
    }

    @Test fun keyboardDoneValidatesAndSavesMinimumSession() {
        val preferences = mutableStateOf(TrackingPreferences())
        compose.setContent {
            DeftTheme {
                TrackingSettingsContent(preferences.value, {}, { preferences.value = it(preferences.value) })
            }
        }
        val field = compose.onNodeWithContentDescription("minimum session · seconds")
        field.performScrollTo().performTextReplacement("0")
        field.performImeAction()
        assertEquals(30, preferences.value.minimumSessionSeconds)
        compose.onNodeWithText("Enter a whole number from 1 to 300.").assertExists()
        field.performTextReplacement("45")
        field.performImeAction()
        assertEquals(45, preferences.value.minimumSessionSeconds)
    }

    @Test fun validatesMinimumSessionSecondsAndAppliesTheBoundary() {
        val preferences = mutableStateOf(TrackingPreferences())
        compose.setContent {
            DeftTheme {
                TrackingSettingsContent(preferences.value, {}, {
                    preferences.value =
                        it(preferences.value)
                })
            }
        }
        val field = compose.onNodeWithContentDescription("minimum session · seconds")
        val apply = compose.onNodeWithContentDescription("apply minimum session")
        field.performScrollTo().performTextReplacement("301")
        apply.performScrollTo().performClick()
        compose.onNodeWithText("Enter a whole number from 1 to 300.").performScrollTo().assertExists()
        assertEquals(30, preferences.value.minimumSessionSeconds)
        field.performScrollTo().performTextReplacement("1")
        apply.performScrollTo().performClick()
        assertEquals(1, preferences.value.minimumSessionSeconds)
        capture("tracking-settings-paper")
    }

    private fun capture(name: String) {
        val file = File("build/reports/screenshots/$name.png").also { it.parentFile?.mkdirs() }
        compose.onRoot().captureRoboImage(
            file.path,
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
        )
    }
}
