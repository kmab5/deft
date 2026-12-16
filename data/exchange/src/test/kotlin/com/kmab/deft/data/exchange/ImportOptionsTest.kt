package com.kmab.deft.data.exchange

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.kmab.deft.core.designsystem.DeftTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-mdpi")
class ImportOptionsTest {
    @get:Rule val compose = createComposeRule()

    @After fun resetScale() = RuntimeEnvironment.setFontScale(1f)

    @Test fun paperShowsThreeDistinctImportActions() = verifyActions(false, 1f)

    @Test fun inkLargeTextKeepsEveryActionReachable() = verifyActions(true, 1.5f)

    @Test fun paperLargeTextAllowsReviewOfAliasProposals() = reviewLink(false)

    @Test fun inkLargeTextAllowsReviewOfAliasProposals() = reviewLink(true)

    private fun reviewLink(dark: Boolean) {
        RuntimeEnvironment.setFontScale(1.5f)
        val credit = ProfileCredit("Pen Name", "author", "Canonical Name")
        val book = ImportBook("A book", listOf(credit.name), credits = listOf(credit))
        val decision = mutableStateOf<ImportDecision?>(ImportDecision(1L))
        compose.setContent {
            DeftTheme(dark) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ImportRowPanel(
                        ImportRow(book, emptyList(), "Conflicting edition identifiers", false),
                        decision.value,
                        null,
                        {},
                        { decision.value = it },
                        true,
                    )
                }
            }
        }
        val toggle = compose.onNodeWithText("Link Pen Name to Canonical Name")
        toggle
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsOff()
            .performClick()
        toggle.assertIsOn()
        compose.runOnIdle { assertEquals(setOf(credit), decision.value?.confirmedLinks) }
    }

    private fun verifyActions(
        dark: Boolean,
        scale: Float,
    ) {
        RuntimeEnvironment.setFontScale(scale)
        val visits = mutableListOf<String>()
        compose.setContent {
            DeftTheme(dark) {
                ImportOptions(true, { visits += "edit" }, { visits += "add" }, { visits += "undo" })
            }
        }
        listOf("Apply an edited profile", "Add reading data", "Undo metadata edits").forEach {
            compose
                .onNodeWithText(it)
                .performScrollTo()
                .assertIsDisplayed()
                .assertHasClickAction()
                .performClick()
        }
        compose.runOnIdle { assertEquals(listOf("edit", "add", "undo"), visits) }
    }
}
