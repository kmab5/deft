package com.kmab.deft.feature.reader

import android.graphics.RectF

internal data class DrawnPagePin(val id: Long, val x: Float, val y: Float)

internal fun groupPagePins(entries: List<FixedReaderEntry>): Map<Int, List<FixedReaderEntry>> =
    entries.filter { it.noteId != null && it.x != null && it.y != null && !it.bookmark }.groupBy { it.page }

internal fun FixedReaderEntry.projectPin(
    crop: PageBounds,
    page: RectF,
): DrawnPagePin? {
    val originalX = x ?: return null
    val originalY = y ?: return null
    if (originalX !in crop.left..crop.right || originalY !in crop.top..crop.bottom) return null
    return DrawnPagePin(
        noteId ?: return null,
        page.left + crop.relativeX(originalX) * page.width(),
        page.top + crop.relativeY(originalY) * page.height(),
    )
}

/** Hit the closest marker. Notes placed on exactly the same spot share one marker. */
internal fun hitPagePins(
    pins: List<DrawnPagePin>,
    x: Float,
    y: Float,
    radius: Float,
): List<Long> {
    fun distance(pin: DrawnPagePin): Float {
        val dx = pin.x - x
        val dy = pin.y - y
        return dx * dx + dy * dy
    }

    val nearest = pins.minByOrNull(::distance) ?: return emptyList()
    if (distance(nearest) > radius * radius) return emptyList()
    return pins.filter { it.x == nearest.x && it.y == nearest.y }.map { it.id }
}
