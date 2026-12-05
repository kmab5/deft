package com.kmab.deft.feature.reader

import android.graphics.RectF
import com.kmab.deft.core.model.FixedFit
import com.kmab.deft.core.model.FixedPosition
import com.kmab.deft.core.model.FixedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test fun nearbyScrollAnimationCanBeInterruptedAndItsPositionRestored() {
        val view = camera(true)
        val target = FixedPosition(page = 1, centerX = .5f)
        val movement = requireNotNull(view.scrollOffsetTo(target))
        view.move(movement.x / 2f, movement.y / 2f)
        val interrupted = view.position
        val restored = camera(true)
        restored.set(interrupted)
        assertEquals(interrupted, restored.position)
        val remaining = requireNotNull(restored.scrollOffsetTo(target))
        restored.move(remaining.x, remaining.y)
        assertEquals(target.page, restored.position.page)
        assertEquals(target.centerX, restored.position.centerX, .001f)
        assertNull(restored.scrollOffsetTo(target.copy(page = 4)))
        restored.prefs = restored.prefs.copy(animateScroll = false)
        assertNull(restored.scrollOffsetTo(target.copy(page = 2)))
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
