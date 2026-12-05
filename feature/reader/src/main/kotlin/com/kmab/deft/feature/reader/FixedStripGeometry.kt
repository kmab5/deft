package com.kmab.deft.feature.reader

import android.graphics.PointF
import android.graphics.RectF
import com.kmab.deft.core.model.FixedPosition

internal fun FixedViewport.addAdjacent(
    visible: MutableMap<Int, RectF>,
    current: RectF,
    step: Int,
) {
    val before = (step < 0) != reversedStrip
    var anchor = current
    var page = position.page + step
    while (page in 0 until count) {
        val edge = stripEdge(anchor, before)
        val outside = if (before) edge <= 0f else edge >= scrollSpan
        if (outside) break
        anchor = neighboringRect(page, edge, before)
        visible[page] = anchor
        page += step
    }
}

private fun FixedViewport.stripEdge(
    rect: RectF,
    before: Boolean,
): Float {
    val low = if (stripHorizontal) rect.left else rect.top
    val high = if (stripHorizontal) rect.right else rect.bottom
    return if (before) low - gap else high + gap
}

private fun FixedViewport.neighboringRect(
    page: Int,
    edge: Float,
    before: Boolean,
): RectF {
    val size = extent(page)
    val crop = dims(page).crop
    val x = crop.relativeX(position.centerX).coerceIn(fixedPageCenterRange(size.width, width))
    val y = crop.relativeY(position.centerY).coerceIn(fixedPageCenterRange(size.height, height))
    val left =
        when {
            !stripHorizontal -> width / 2f - x * size.width
            before -> edge - size.width
            else -> edge
        }
    val top =
        when {
            stripHorizontal -> height / 2f - y * size.height
            before -> edge - size.height
            else -> edge
        }
    return RectF(left, top, left + size.width, top + size.height)
}

/** Animate within this page or to its neighbor. Far jumps go straight to the requested locator. */
internal fun FixedViewport.scrollOffsetTo(destination: FixedPosition): PointF? {
    val step = destination.page - position.page
    val animate = prefs.continuous && prefs.animateScroll
    if (!animate || step !in -1..1 || position.zoom != destination.zoom) return null
    val current = currentRect()
    val before = (step < 0) != reversedStrip
    val rect = if (step == 0) current else neighboringRect(destination.page, stripEdge(current, before), before)
    val crop = dims(destination.page).crop
    return PointF(
        rect.left + crop.relativeX(destination.centerX) * rect.width() - width / 2f,
        rect.top + crop.relativeY(destination.centerY) * rect.height() - height / 2f,
    )
}
