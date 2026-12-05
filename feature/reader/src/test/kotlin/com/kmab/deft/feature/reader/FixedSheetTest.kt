package com.kmab.deft.feature.reader

import android.graphics.Bitmap
import android.graphics.RectF
import android.util.Size
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.kmab.deft.core.designsystem.DeftTheme
import com.kmab.deft.core.model.ExtractedMetadata
import com.kmab.deft.core.model.FixedFit
import com.kmab.deft.core.model.FixedPosition
import com.kmab.deft.core.model.FixedPreferences
import com.kmab.deft.format.fixed.PageSource
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FixedSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test fun restoringRetainsTheSelectedPinIncludingAnExplicitlyClearedSelection() {
        val origin = FixedPosition()
        val prefs = FixedPreferences(true, FixedFit.WIDTH)
        val launch = FixedReaderEntry("Launch note", 0, false, .3f, .4f)
        val selected = FixedReaderEntry("Later note", 2, false, .1f, .8f)
        val restoration = StateRestorationTester(compose)
        lateinit var ui: FixedReaderUi
        restoration.setContent {
            ui = rememberSaveable(saver = FixedReaderUi.saver(origin, prefs)) { FixedReaderUi(origin, prefs, launch) }
        }
        compose.runOnIdle { ui.go(selected) }
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle {
            assertEquals(selected, ui.activePin)
            ui.returnToLast()
        }
        restoration.emulateSavedInstanceStateRestore()
        compose.runOnIdle { assertEquals(null, ui.activePin) }
    }

    @Test fun goToOffersBothRepeatedLabelsAndExplicitPhysicalIndex() {
        var destination: Int? = null
        val source = labelSource()
        compose.setContent { DeftTheme(darkTheme = false) { FixedGoSheet(source, { destination = it }, {}) } }
        compose.onNodeWithText("Page, label or contents title").performTextInput("2")
        val matchingLabel = compose.onAllNodesWithText("Page 2 · file page 8 of 12")
        compose.waitUntil { matchingLabel.fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("File page 2 of 12").assertExists()
        compose.onNodeWithText("Page 2 · file page 4 of 12").assertExists()
        compose.onNodeWithText("Page 2 · file page 8 of 12").performClick()
        assertEquals(7, destination)
    }

    @Test fun resolvesContentsTitlesAndDisplayedPageLabels() =
        runBlocking {
            val source = labelSource()
            assertEquals(listOf(9), source.findPages(" side  story ").map { it.page })
            assertEquals(listOf(3, 7), source.findPages("Page 2").map { it.page })
            assertEquals(listOf(1), source.findPages("file page 2").map { it.page })
        }

    @Test fun viewSheetJumpsDirectlyAndShowsCurrentZoom() {
        var destination: Int? = null
        var zoomFactor: Float? = null
        val source = labelSource()
        compose.setContent {
            DeftTheme(darkTheme = false) {
                FixedViewSheet(
                    FixedPreferences(true, FixedFit.WIDTH),
                    com.kmab.deft.core.model.BookFormat.PDF,
                    { _, _ -> },
                    source,
                    { destination = it },
                    150,
                    { zoomFactor = it },
                    {},
                )
            }
        }
        compose.onNodeWithText("150%").assertExists()
        compose.onNodeWithContentDescription("Zoom out").performClick()
        assertEquals(1f / ACCESSIBLE_ZOOM_STEP, zoomFactor)
        compose.onNodeWithText("Go to page").performTextInput("8")
        compose.onNodeWithContentDescription("Go to page").performClick()
        compose.waitUntil { destination == 7 }
        compose.onNodeWithText("Go to page").performTextReplacement("2")
        compose.onNodeWithContentDescription("Go to page").performClick()
        val matching = compose.onAllNodesWithText("Page 2 · file page 4")
        compose.waitUntil { matching.fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("File page 2").assertExists()
        compose.onNodeWithText("Page 2 · file page 4").performScrollTo().performClick()
        assertEquals(3, destination)
    }

    @Test fun wholePageIsSelectedAndChooseSpotIsExplicit() {
        var choose = false
        compose.setContent {
            DeftTheme(darkTheme = false) {
                FixedNoteSheet(5, false, "", {}, {}, { choose = true }, {}, {})
            }
        }
        compose.onNodeWithText("Whole page").assertIsSelected()
        compose.onNodeWithText("Choose a spot").performClick()
        assertTrue(choose)
    }

    @Test fun disablingPagedAnimationsCommitsSwipesAndTimedTurnsImmediately() {
        val canvas =
            FixedPageCanvas(
                ApplicationProvider.getApplicationContext(),
                labelSource(),
                FixedPosition(),
                FixedPreferences(continuous = false, fit = FixedFit.WIDTH, animateScroll = false),
            )
        try {
            canvas.layout(0, 0, 600, 800)
            canvas.trackDrag(-350f)
            canvas.releaseDrag(0f, cancelled = false)
            assertEquals(1, canvas.camera.position.page)
            assertTrue(canvas.advanceAutomatically(0f))
            assertEquals(2, canvas.camera.position.page)
            assertTrue(!canvas.manualMotionInProgress)
        } finally {
            canvas.release()
        }
    }

    @Test fun restartingPlaybackLeavesAnInFlightManualFlingInControl() =
        runBlocking {
            val canvas =
                FixedPageCanvas(
                    ApplicationProvider.getApplicationContext(),
                    labelSource(),
                    FixedPosition(),
                    FixedPreferences(continuous = true, fit = FixedFit.WIDTH, animateScroll = false),
                )
            canvas.layout(0, 0, 600, 800)
            canvas.startFling(3000)
            val position = canvas.camera.position
            val frames = BroadcastFrameClock()
            val job = launch(frames, start = CoroutineStart.UNDISPATCHED) { canvas.playAtInterval(1) }
            try {
                assertTrue(canvas.manualMotionInProgress)
                frames.sendFrame(0L)
                yield()
                frames.sendFrame(16_000_000L)
                yield()
                assertEquals(position, canvas.camera.position)
            } finally {
                job.cancel()
                canvas.release()
            }
        }

    private fun labelSource() =
        object : PageSource {
            override val outline =
                listOf(
                    com.kmab.deft.format.fixed
                        .OutlineEntry("Side Story", 9),
                )
            override val pageCount = 12

            override fun label(page: Int): String? =
                when (page) {
                    0 -> throw java.io.IOException("Unreadable page label")
                    3, 7 -> "2"
                    else -> null
                }

            override fun size(page: Int) = Size(2, 2)

            override fun render(
                page: Int,
                target: Bitmap,
                region: RectF,
            ) = Unit

            override fun metadata() = ExtractedMetadata.EMPTY

            override fun close() = Unit
        }
}
