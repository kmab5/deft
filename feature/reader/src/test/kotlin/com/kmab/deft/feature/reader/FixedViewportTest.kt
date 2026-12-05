package com.kmab.deft.feature.reader

import com.kmab.deft.core.model.FixedFit
import com.kmab.deft.core.model.FixedPosition
import com.kmab.deft.core.model.FixedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FixedViewportTest {
    private fun camera(
        continuous: Boolean,
        rtl: Boolean = false,
    ): FixedViewport =
        FixedViewport(
            512,
            FixedPreferences(continuous, FixedFit.WIDTH, rtl = rtl),
            FixedPosition(),
            { FixedDimensions(600, 800, PageBounds(.1f, .1f, .9f, .9f)) },
            gap = 4f,
        ).apply {
            width = 600
            height = 800
        }

    @Test fun automaticScrollingCrossesPageGapsAndStopsAtTheLastVisibleEdge() {
        val view = camera(true)
        view.set(FixedPosition(510, centerY = 1f))
        assertTrue(view.advanceAutomatically(2f))
        assertTrue(view.advanceAutomatically(4f))
        assertEquals(511, view.position.page)
        assertTrue(view.advanceAutomatically(800f))
        assertFalse(view.advanceAutomatically(1f))
    }

    @Test fun automaticPageTurnsFollowPhysicalOrderInRtlAndStopAfterLastPage() {
        val view = camera(false, rtl = true)
        view.set(FixedPosition(510))
        assertTrue(view.advanceAutomatically(0f))
        assertEquals(511, view.position.page)
        assertFalse(view.advanceAutomatically(0f))
    }

    @Test fun firstPageRetainsTheCenterLineThroughTheDivider() {
        val view = camera(true)
        view.move(0f, 403f)
        assertEquals(0, view.position.page)
        view.move(0f, 1f)
        assertEquals(1, view.position.page)
        assertEquals(0f, view.position.centerY, .0001f)
        view.move(0f, -1f)
        assertEquals(0, view.position.page)
    }

    @Test fun horizontalStripSelectsTheNextPageWhenItsLeadingEdgePassesTheCenter() {
        val view = camera(true)
        view.prefs = view.prefs.copy(horizontal = true)
        view.move(303f, 0f)
        assertEquals(0, view.position.page)
        view.move(1f, 0f)
        assertEquals(1, view.position.page)
        assertEquals(0f, view.position.centerX, .0001f)
        view.move(-1f, 0f)
        assertEquals(0, view.position.page)
    }

    @Test fun horizontalRtlUsesTheRightEdgeAndRestoresThePhysicalPageCenter() {
        val view = camera(true, rtl = true)
        view.prefs = view.prefs.copy(horizontal = true, crop = true)
        view.move(-304f, 0f)
        assertEquals(1, view.position.page)
        assertEquals(.9f, view.position.centerX, .0001f)
        val restore = camera(true, rtl = true)
        restore.prefs = view.prefs
        restore.set(view.position)
        assertEquals(view.position, restore.position)
        restore.move(1f, 0f)
        assertEquals(0, restore.position.page)
    }

    @Test fun horizontalPlaybackFollowsTheRtlAxisAndEndsAtTheLastPage() {
        val view = camera(true, rtl = true)
        view.prefs = view.prefs.copy(horizontal = true)
        view.set(FixedPosition(510, centerX = 0f))
        assertTrue(view.advanceAutomatically(4f))
        assertEquals(511, view.position.page)
        assertTrue(view.advanceAutomatically(600f))
        assertFalse(view.advanceAutomatically(1f))
    }

    @Test fun pagedPanCannotChangeTheCurrentPhysicalPageEvenWhenItReachesTheEdge() {
        val view = camera(false)
        view.zoom(2f, 300f, 400f)
        assertFalse(view.atHorizontalEdge(1))
        view.move(2000f, 10000f)
        assertEquals(0, view.position.page)
        assertTrue(view.atHorizontalEdge(1))
        view.move(-10000f, -10000f)
        assertTrue(view.atHorizontalEdge(-1))
    }

    @Test fun rtlTurnStartsAtTopRightOfZoomedPage() {
        val view = camera(false, rtl = true)
        view.zoom(2f, 300f, 400f)
        view.set(view.target(1))
        assertEquals(.75f, view.position.centerX, .0001f)
        assertEquals(.25f, view.position.centerY, .0001f)
    }

    @Test fun notesInCroppedWhitespaceCanStillBeRevisited() {
        val view = camera(false)
        view.prefs = view.prefs.copy(crop = true)
        view.focusPin = FixedReaderEntry("Margin note", 1, false, .01f, .5f)
        assertEquals(PageBounds(), view.dims(1).crop)
        assertEquals(.1f, view.dims(2).crop.left, 0f)
    }
}
