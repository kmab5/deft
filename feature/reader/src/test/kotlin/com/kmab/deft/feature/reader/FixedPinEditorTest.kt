package com.kmab.deft.feature.reader

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.kmab.deft.core.designsystem.DeftTheme
import com.kmab.deft.core.model.HighlightColor
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w393dp-h852dp-mdpi")
class FixedPinEditorTest {
    @get:Rule val compose = createComposeRule()

    @Test fun editTargetsChosenOverlappingPinAndKeepsTheDraftAcrossRecreation() {
        val notes =
            listOf(
                FixedReaderEntry("First", 1, false, .4f, .5f, 7L, HighlightColor.AMBER),
                FixedReaderEntry("Second", 1, false, .4f, .5f, 9L, HighlightColor.GREEN),
            )
        val edits = mutableListOf<Triple<Long, HighlightColor, String?>>()
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            DeftTheme(darkTheme = false) {
                FixedPinnedNotesSheet(notes, { id, color, text -> edits.add(Triple(id, color, text)) }, {})
            }
        }
        compose.onAllNodesWithText("Edit")[1].performScrollTo().performClick()
        compose.onNodeWithText("Second").performTextReplacement("Discard this")
        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        assertEquals(emptyList<Triple<Long, HighlightColor, String?>>(), edits)
        compose.onAllNodesWithText("Edit")[1].performScrollTo().performClick()
        compose.onNodeWithText("green").assertIsSelected()
        compose.onNodeWithText("Second").performTextReplacement("Updated")
        compose.onNodeWithText("amber").performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Updated").assertExists()
        compose.onNodeWithText("amber").assertIsSelected()
        compose.onNodeWithText("Save note").performScrollTo().performClick()
        assertEquals(listOf(Triple(9L, HighlightColor.AMBER, "Updated")), edits)
    }
}
