package com.kmab.deft.feature.reader

import android.graphics.RectF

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
