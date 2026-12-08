package com.kmab.deft.feature.settings

import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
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
import com.kmab.deft.core.model.AppTheme
import org.junit.After
import org.junit.Assert.assertEquals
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
class AppearanceSettingsTest {
    @get:Rule val compose = createComposeRule()

    @After fun resetScale() = RuntimeEnvironment.setFontScale(1f)

    @Test fun selectingThemeChangesSelectionAndCelebrationsRemainIndependent() {
        val theme = mutableStateOf(AppTheme.System)
        val celebrations = mutableStateOf(true)
        compose.setContent {
            DeftTheme(darkTheme = theme.value.isDark(systemDark = false)) {
                AppearanceSettingsContent(
                    theme = theme.value,
                    celebrations = celebrations.value,
                    onBack = {},
                    onTheme = { theme.value = it },
                    onCelebrations = { celebrations.value = it },
                )
            }
        }
        compose.onNodeWithText("system").assertIsSelected()
        capture("appearance-settings-paper")
        compose.onNodeWithText("dark").performClick()
        assertEquals(AppTheme.Dark, theme.value)
        compose.onNodeWithText("dark").assertIsSelected()
        compose.onNodeWithText("system").assertIsNotSelected()
        assertEquals(true, celebrations.value)
        capture("appearance-settings-ink")
        compose.onNodeWithText("celebrations").performScrollTo().performClick()
        assertEquals(false, celebrations.value)
        assertEquals(AppTheme.Dark, theme.value)
    }

    @Test fun aboutShowsVersionAndOpensLinksOnlyWhenTapped() {
        RuntimeEnvironment.setFontScale(1.5f)
        var openedUri: String? = null
        compose.setContent {
            DeftTheme(darkTheme = true) { AboutContent("0.3.2", {}, { openedUri = it }) }
        }
        capture("settings-about-ink-large")
        compose.onNodeWithText("version 0.3.2").assertExists()
        compose.onNodeWithText("GPL-3.0").performScrollTo().assertExists()
        compose.onNodeWithText("privacy").performScrollTo().assertExists()
        assertEquals(null, openedUri)
        compose.onNodeWithText("kmab").performScrollTo().performClick()
        assertEquals("https://kmab5.github.io", openedUri)
        compose.onNodeWithText("GPL-3.0").performScrollTo().performClick()
        assertEquals("https://github.com/kmab5/deft/blob/main/LICENSE", openedUri)
        compose.onNodeWithText("source code").performScrollTo().performClick()
        assertEquals("https://github.com/kmab5/deft", openedUri)
    }

    @Test fun aboutLightThemeShowsCompactLinkGroup() {
        compose.setContent { DeftTheme(darkTheme = false) { AboutContent("0.3.2", {}, {}) } }
        compose.onNodeWithText("kmab").assertExists()
        // Without an updates slot the section leaves no empty panel behind.
        compose.onNodeWithTag("about-updates").assertDoesNotExist()
        capture("settings-about-paper")
    }

    @Test fun aboutFeedbackOpensThePrefilledFormOnlyWhenTapped() {
        RuntimeEnvironment.setFontScale(1.5f)
        var openedUri: String? = null
        compose.setContent {
            DeftTheme(darkTheme = true) { AboutContent("1.1.0-2", {}, { openedUri = it }, androidRelease = "16") }
        }
        compose.onNodeWithText("feedback").performScrollTo().assertExists()
        compose
            .onNodeWithText("Opens the feedback page in your browser. Nothing is sent until you submit the form.")
            .performScrollTo()
            .assertExists()
        assertEquals(null, openedUri)
        val form = "https://kmab5.github.io/kmab-feedback/?product=deft"
        val context = "source=android&version=1.1.0-2&ctx_android=16"
        compose.onNodeWithText("report a bug").performScrollTo().performClick()
        assertEquals("$form&type=bug&$context", openedUri)
        compose.onNodeWithText("suggest an idea").performScrollTo().performClick()
        assertEquals("$form&type=idea&$context", openedUri)
        compose.onNodeWithText("other feedback").performScrollTo().performClick()
        assertEquals("$form&type=other&$context", openedUri)
    }

    @Test fun aboutPlacesTheUpdatesSlotInItsOwnPanel() {
        compose.setContent {
            DeftTheme(darkTheme = false) {
                AboutContent("1.1.0", {}, {}, updates = { Text("updates slot") })
            }
        }
        compose.onNodeWithTag("about-updates").assertExists()
        compose.onNodeWithText("updates slot").assertExists()
        compose.onNodeWithText("privacy").performScrollTo().assertExists()
        capture("settings-about-paper-updates")
    }

    @Test fun aboutPrivacyDescribesEveryNetworkRequest() {
        compose.setContent { DeftTheme(darkTheme = false) { AboutContent("1.1.0", {}, {}) } }
        compose
            .onNodeWithText("asks GitHub whether a newer release exists", substring = true)
            .performScrollTo()
            .assertExists()
        compose.onNodeWithText("Feedback opens a web page in your browser.", substring = true).assertExists()
    }

    private fun capture(name: String) {
        val output = File("build/reports/screenshots/$name.png").also { it.parentFile?.mkdirs() }
        compose.onRoot().captureRoboImage(
            output.path,
            roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record),
        )
    }
}
