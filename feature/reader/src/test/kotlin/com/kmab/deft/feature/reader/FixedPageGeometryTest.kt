package com.kmab.deft.feature.reader

import com.kmab.deft.core.model.FixedFit
import org.junit.Assert.assertEquals
import org.junit.Test

class FixedPageGeometryTest {
    @Test fun lowerPageBecomesCurrentAtItsTopBorderAndTheGapKeepsThePreviousPage() {
        val height: (Int) -> Float = { if (it == 0) 800f else 400f }
        assertEquals(PageAxis(0, 803f), PageAxis(0, 803f).rebase(2, 4f, height))
        assertEquals(PageAxis(1, 0f), PageAxis(0, 804f).rebase(2, 4f, height))
        assertEquals(PageAxis(0, 803f), PageAxis(1, -1f).rebase(2, 4f, height))
    }

    @Test fun pinCoordinatesReferToOriginalPageAfterCropAndZoom() {
        val crop = PageBounds(.1f, .2f, .9f, .8f)
        val dimensions = FixedDimensions(1000, 1500, crop)
        val page = dimensions.display(600, 1000, FixedFit.WIDTH, 2f)
        assertEquals(1200f, page.width, .001f)
        val x = crop.originalX(.25f)
        val y = crop.originalY(.75f)
        assertEquals(.3f, x, .0001f)
        assertEquals(.65f, y, .0001f)
        assertEquals(.25f, crop.relativeX(x), .0001f)
        assertEquals(.75f, crop.relativeY(y), .0001f)
    }
}
