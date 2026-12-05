package com.kmab.deft.feature.reader

import android.graphics.RectF

internal data class DrawnPagePin(
    val id: Long,
    val x: Float,
    val y: Float,
)

internal fun groupPagePins(entries: List<FixedReaderEntry>): Map<Int, List<FixedReaderEntry>> =
    entries.filter { it.noteId != null && it.x != null && it.y != null && !it.bookmark }.groupBy { it.page }

internal fun FixedReaderEntry.projectPin(
    crop: PageBounds,
    page: RectF,
): DrawnPagePin? {
    if (noteId == null || x == null || y == null) return null
    return if (x in crop.left..crop.right && y in crop.top..crop.bottom) {
        DrawnPagePin(
            noteId,
            page.left + crop.relativeX(x) * page.width(),
            page.top + crop.relativeY(y) * page.height(),
        )
    } else {
        null
    }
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

    val nearest = pins.minByOrNull(::distance)
    if (nearest == null || distance(nearest) > radius * radius) return emptyList()
    return pins.filter { it.x == nearest.x && it.y == nearest.y }.map { it.id }
}
