package com.kmab.deft.feature.reader

import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FixedPagePinsTest {
    private val entry = FixedReaderEntry("Question", 1, false, .5f, .75f, 8L)

    @Test fun mapsOriginalCoordinatesToTheDisplayedPageAndExcludesCroppedMargin() {
        val crop = PageBounds(.25f, .25f, .75f, .75f)
        val page = RectF(-100f, -40f, 300f, 160f)
        assertEquals(DrawnPagePin(8L, 100f, 160f), entry.projectPin(crop, page))
        assertNull(entry.copy(x = .125f).projectPin(crop, page))
        assertEquals(DrawnPagePin(8L, -50f, 110f), entry.copy(x = .125f).projectPin(PageBounds(), page))
    }

    @Test fun onlyPhysicalPointNotesGetMarkers() {
        val entries =
            listOf(entry, entry.copy(x = null, y = null), entry.copy(bookmark = true), entry.copy(noteId = null))
        assertEquals(mapOf(1 to listOf(entry)), groupPagePins(entries))
    }

    @Test fun hitsClosestSpotByNoteIdentityAndKeepsCoincidentNotesReadable() {
        val pins = listOf(DrawnPagePin(3, 10f, 10f), DrawnPagePin(8, 15f, 10f), DrawnPagePin(9, 15f, 10f))
        assertEquals(listOf(3L), hitPagePins(pins, 11f, 10f, 24f))
        assertEquals(listOf(8L, 9L), hitPagePins(pins, 16f, 11f, 24f))
        assertEquals(emptyList<Long>(), hitPagePins(pins, 40f, 10f, 24f))
    }
}
