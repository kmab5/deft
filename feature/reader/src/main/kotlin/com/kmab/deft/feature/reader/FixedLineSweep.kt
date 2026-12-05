package com.kmab.deft.feature.reader

import com.kmab.deft.core.model.FixedPosition

internal fun FixedViewport.canSweep() =
    prefs.lineSweep && position.zoom > 1f && extent(position.page).width > width + 1f

/** Sweep a cropped physical page in reading order; preserve a band of overlap between rows. */
internal fun FixedViewport.advanceSweep(
    distance: Float,
    verticalSeconds: Int,
    enterPage: (FixedPosition) -> Unit = ::set,
): Boolean {
    val p = position
    val crop = dims(p.page).crop
    val extent = extent(p.page)
    val halfX = (width / extent.width / 2f).coerceAtMost(PAGE_MIDPOINT)
    val halfY = (height / extent.height / 2f).coerceAtMost(PAGE_MIDPOINT)
    val start = if (prefs.rtl) 1f - halfX else halfX
    val end = 1f - start
    val direction = if (prefs.rtl) -1 else 1
    val x = crop.relativeX(p.centerX).coerceIn(halfX, 1f - halfX)
    val y = crop.relativeY(p.centerY).coerceIn(halfY, 1f - halfY)
    val done = direction * (end - x) <= SWEEP_EPSILON
    val next =
        when {
            !done ->
                p.copy(
                    centerX =
                        crop.originalX(
                            (x + direction * distance / extent.width).coerceIn(
                                halfX,
                                1f - halfX,
                            ),
                        ),
                )
            y < 1f - halfY - SWEEP_EPSILON -> {
                val rowDuration = (extent.width / width - 1f) * prefs.sweepSeconds
                val step = (rowDuration / verticalSeconds).coerceIn(MIN_ROW, MAX_ROW) * height / extent.height
                p.copy(centerX = crop.originalX(start), centerY = crop.originalY((y + step).coerceAtMost(1f - halfY)))
            }
            p.page + 1 < count -> {
                val nextCrop = dims(p.page + 1).crop
                val nextExtent = extent(p.page + 1)
                val half = (width / nextExtent.width / 2f).coerceAtMost(PAGE_MIDPOINT)
                FixedPosition(
                    p.page + 1,
                    p.zoom,
                    nextCrop.originalX(if (prefs.rtl) 1f - half else half),
                    nextCrop.originalY((height / nextExtent.height / 2f).coerceAtMost(PAGE_MIDPOINT)),
                )
            }
            else -> return false
        }
    if (next.page != p.page) enterPage(next) else set(next)
    return true
}

private const val PAGE_MIDPOINT = .5f
private const val SWEEP_EPSILON = .00001f
private const val MIN_ROW = .03f
private const val MAX_ROW = .8f
