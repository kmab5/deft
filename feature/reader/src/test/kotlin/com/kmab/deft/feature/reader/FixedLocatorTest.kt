package com.kmab.deft.feature.reader

import com.kmab.deft.core.model.FixedPosition
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FixedLocatorTest {
    @Test fun viewportSurvivesReopeningAndMultipleNotesCanShareAPage() {
        val view = FixedPosition(199, 2.5f, .16f, .91f)
        val saved = FixedLocator.reading(view, 500)
        assertEquals(view, FixedLocator.position(saved.locatorJson))
        assertEquals(200, saved.position)
        assertEquals(.4, saved.totalProgression, 0.0)
        val first = FixedLocator.note(view.page, view.centerX, view.centerY)
        assertNotEquals(first, FixedLocator.note(view.page, view.centerX, view.centerY))
        assertEquals(view.copy(zoom = 1f), FixedLocator.position(first))
        val whole = FixedLocator.note(199, null, null)
        assertFalse(JSONObject(whole).getJSONObject("locations").has("x"))
        assertEquals(FixedPosition(199), FixedLocator.position(whole))
        assertNull(FixedLocator.position("""{"href":"page/3","locations":{"page":4}}"""))
    }
}
