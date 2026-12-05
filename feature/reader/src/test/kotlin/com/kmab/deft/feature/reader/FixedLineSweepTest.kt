package com.kmab.deft.feature.reader

import com.kmab.deft.core.model.FixedFit
import com.kmab.deft.core.model.FixedPosition
import com.kmab.deft.core.model.FixedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FixedLineSweepTest {
    @Test fun advancesRowsAtTheSelectedSpeedAndStopsAtTheLastEdge() {
        val camera = camera(false)
        assertTrue(camera.canSweep())
        camera.advanceSweep(100f, 24)
        assertEquals(.75f, camera.position.centerX, .001f)
        camera.advanceSweep(1f, 24)
        assertEquals(.25f, camera.position.centerX, .001f)
        assertEquals(.5f, camera.position.centerY, .001f)
        camera.set(FixedPosition(0, 2f, .75f, .75f))
        assertTrue(camera.advanceSweep(1f, 24))
        assertEquals(FixedPosition(1, 2f, .25f, .25f), camera.position)
        camera.set(FixedPosition(1, 2f, .75f, .75f))
        assertFalse(camera.advanceSweep(1f, 24))
    }

    @Test fun rightToLeftSweepStartsTheNextRowAtTheRightEdge() {
        val camera = camera(true)
        camera.advanceSweep(100f, 24)
        assertEquals(.25f, camera.position.centerX, .001f)
        camera.advanceSweep(1f, 24)
        assertEquals(.75f, camera.position.centerX, .001f)
    }

    @Test fun horizontalStripReadsEveryRowBeforeCrossingThePageBoundary() {
        val camera = camera(true)
        camera.prefs = camera.prefs.copy(continuous = true, horizontal = true)
        camera.set(FixedPosition(0, 2f, .25f, .25f))
        assertTrue(camera.advanceSweep(1f, 24))
        assertEquals(FixedPosition(0, 2f, .75f, .5f), camera.position)
        camera.set(FixedPosition(0, 2f, .25f, .75f))
        assertTrue(camera.advanceSweep(1f, 24))
        assertEquals(FixedPosition(1, 2f, .75f, .25f), camera.position)
        camera.set(FixedPosition(1, 2f, .25f, .75f))
        assertFalse(camera.advanceSweep(1f, 24))
    }

    private fun camera(rtl: Boolean) =
        FixedViewport(
            2,
            FixedPreferences(false, FixedFit.PAGE, rtl = rtl, lineSweep = true, sweepSeconds = 12),
            FixedPosition(0, 2f, if (rtl) .75f else .25f, .25f),
            { FixedDimensions(100, 100) },
            0f,
        ).apply {
            width = 100
            height = 100
        }
}
