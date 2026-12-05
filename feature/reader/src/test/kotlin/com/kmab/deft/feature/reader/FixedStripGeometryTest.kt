package com.kmab.deft.feature.reader

import android.graphics.RectF
import com.kmab.deft.core.model.FixedFit
import com.kmab.deft.core.model.FixedPosition
import com.kmab.deft.core.model.FixedPreferences
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FixedStripGeometryTest {
    @Test fun horizontalStripPlacesTheNextPageOnTheReadingSide() {
        for (rtl in listOf(false, true)) {
            val view = camera(rtl)
            val direction = if (rtl) -1 else 1
            view.move(150f * direction, 0f)
            val current = view.currentRect()
            val pages = mutableMapOf<Int, RectF>()
            view.addAdjacent(pages, current, 1)
            val next = pages.getValue(1)
            if (rtl) {
                assertEquals(current.left - view.gap, next.right, .001f)
            } else {
                assertEquals(current.right + view.gap, next.left, .001f)
            }
        }
    }

    @Test fun horizontalDragCanResumeFromASavedPositionWithAnimationsDisabled() {
        val view = camera(true)
        view.move(-250f, 0f)
        val restored = camera(true)
        restored.prefs = restored.prefs.copy(animateScroll = false)
        restored.set(view.position)
        assertEquals(view.position, restored.position)
        view.move(-250f, 0f)
        restored.move(-250f, 0f)
        assertEquals(1, restored.position.page)
        assertEquals(view.position, restored.position)
    }

    private fun camera(rtl: Boolean) =
        FixedViewport(
            count = 5,
            prefs = FixedPreferences(true, FixedFit.WIDTH, rtl = rtl, horizontal = true),
            initial = FixedPosition(),
            pageDimensions = { FixedDimensions(600, 800) },
            gap = 4f,
        ).apply {
            width = 600
            height = 800
        }
}
