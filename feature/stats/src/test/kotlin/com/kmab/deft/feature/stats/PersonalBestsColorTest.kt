package com.kmab.deft.feature.stats

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import com.kmab.deft.core.designsystem.DeftColors
import com.kmab.deft.core.designsystem.DeftTheme
import com.kmab.deft.tracking.PersonalRecords
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PersonalBestsColorTest {
    @get:Rule val compose = createComposeRule()

    @Test fun inkShowsPersonalBestValuesInPurple() = assertPurple(true, DeftColors.Ink)

    @Test fun paperShowsPersonalBestValuesInPurple() = assertPurple(false, DeftColors.Paper)

    private fun assertPurple(
        dark: Boolean,
        colors: DeftColors,
    ) {
        compose.setContent {
            DeftTheme(darkTheme = dark) {
                Column {
                    PersonalBests(PersonalRecords(7500, 9000, 412, 63.0, 12, 4))
                    ValueRow("Average speed", "41 pages/h")
                }
            }
        }
        listOf("2h 5m", "2h 30m", "412 pages", "63 pages/h", "12 days", "4").forEach {
            assertEquals(it, colors.accentText, colorOf(it))
        }
        assertEquals(colors.muted, colorOf("longest session"))
        assertEquals(colors.text, colorOf("41 pages/h"))
    }

    private fun colorOf(text: String): Color {
        val results = mutableListOf<TextLayoutResult>()
        val node = compose.onNodeWithText(text).fetchSemanticsNode()
        node.config
            .getOrNull(SemanticsActions.GetTextLayoutResult)
            ?.action
            ?.invoke(results)
        return results
            .single()
            .layoutInput.style.color
    }
}
