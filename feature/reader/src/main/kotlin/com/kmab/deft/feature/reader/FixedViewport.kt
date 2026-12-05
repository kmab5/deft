package com.kmab.deft.feature.reader

import android.graphics.RectF
import com.kmab.deft.core.model.FixedPosition
import com.kmab.deft.core.model.FixedPreferences

private const val FALLBACK_WIDTH = 3
private const val FALLBACK_HEIGHT = 4
private val fallbackDimensions = FixedDimensions(FALLBACK_WIDTH, FALLBACK_HEIGHT)
private const val PAGE_CENTER = .5f
internal const val MAX_ZOOM = 8f
private const val EDGE_TOLERANCE = .0001f

/** Camera coordinates are always measured on the original physical page. */
internal class FixedViewport(
    val count: Int,
    var prefs: FixedPreferences,
    initial: FixedPosition,
    private val pageDimensions: (Int) -> FixedDimensions?,
    val gap: Float,
) {
    var width = 1
    var height = 1
    var position = initial.copy(page = initial.page.coerceIn(0, count - 1))
    private var gapOffset = 0f
    var focusPin: FixedReaderEntry? = null

    fun dims(page: Int): FixedDimensions {
        val original = pageDimensions(page) ?: fallbackDimensions
        val pin = focusPin?.takeIf { it.page == page }
        val pinInMargin = pin?.outside(original.crop) == true
        return if (prefs.crop && !pinInMargin) original else original.copy(crop = PageBounds())
    }

    fun extent(page: Int): PageExtent = dims(page).display(width, height, prefs.fit, position.zoom)

    fun set(pos: FixedPosition) {
        position = pos.copy(page = pos.page.coerceIn(0, count - 1))
        gapOffset = 0f
        if (pageDimensions(position.page) != null) constrain()
    }

    fun constrain() {
        val p = position
        val crop = dims(p.page).crop
        val extent = extent(p.page)
        val x = crop.relativeX(p.centerX).coerceIn(limits(extent.width, width))
        val yRange = limits(extent.height, height)
        val min = if (prefs.continuous && p.page != 0) 0f else yRange.start
        val max = if (prefs.continuous && p.page != count - 1) 1f else yRange.endInclusive
        val y = crop.relativeY(p.centerY).coerceIn(min, max)
        position = p.copy(centerX = crop.originalX(x), centerY = crop.originalY(y))
    }

    fun move(
        dx: Float,
        dy: Float,
    ) {
        val p = position
        val crop = dims(p.page).crop
        val extent = extent(p.page)
        val x = crop.originalX((crop.relativeX(p.centerX) + dx / extent.width).coerceIn(0f, 1f))
        if (!prefs.continuous) {
            set(
                p.copy(
                    centerX = x,
                    centerY = crop.originalY((crop.relativeY(p.centerY) + dy / extent.height).coerceIn(0f, 1f)),
                ),
            )
            return
        }
        val axis =
            PageAxis(p.page, crop.relativeY(p.centerY) * extent.height + gapOffset + dy)
                .rebase(count, gap) { extent(it).height }
        val destHeight = extent(axis.page).height
        gapOffset = (axis.offset - destHeight).coerceIn(0f, gap)
        position =
            p.copy(
                page = axis.page,
                centerX = x,
                centerY = dims(axis.page).crop.originalY((axis.offset / destHeight).coerceIn(0f, 1f)),
            )
        constrain()
    }

    fun zoom(
        scale: Float,
        focusX: Float,
        focusY: Float,
    ) {
        val newZoom = (position.zoom * scale).coerceIn(1f, MAX_ZOOM)
        val ratio = newZoom / position.zoom
        position = position.copy(zoom = newZoom)
        move((focusX - width / 2f) * (ratio - 1f), (focusY - height / 2f) * (ratio - 1f))
    }

    fun advanceAutomatically(distance: Float): Boolean {
        if (prefs.continuous) {
            val extent = extent(position.page)
            val bottom = dims(position.page).crop.relativeY(position.centerY)
            if (position.page == count - 1 && bottom >= limits(extent.height, height).endInclusive) return false
            move(0f, distance)
        } else {
            if (position.page == count - 1) return false
            set(target(position.page + 1))
        }
        return true
    }

    fun target(page: Int) =
        FixedPosition(
            page = page.coerceIn(0, count - 1),
            zoom = position.zoom,
            centerX = if (prefs.rtl) 1f else 0f,
            centerY = 0f,
        )

    fun atHorizontalEdge(direction: Int): Boolean {
        val p = position
        val range = limits(extent(p.page).width, width)
        val x = dims(p.page).crop.relativeX(p.centerX)
        return if (direction > 0) x >= range.endInclusive - EDGE_TOLERANCE else x <= range.start + EDGE_TOLERANCE
    }

    fun currentRect(): RectF {
        val p = position
        val crop = dims(p.page).crop
        val extent = extent(p.page)
        val left = width / 2f - extent.width * crop.relativeX(p.centerX)
        val top = height / 2f - extent.height * crop.relativeY(p.centerY) - gapOffset
        return RectF(left, top, left + extent.width, top + extent.height)
    }

    fun adjacentRect(
        page: Int,
        top: Float,
    ): RectF {
        val e = extent(page)
        val fraction = dims(page).crop.relativeX(position.centerX).coerceIn(limits(e.width, width))
        val left = width / 2f - fraction * e.width
        return RectF(left, top, left + e.width, top + e.height)
    }
}

private fun limits(
    total: Float,
    viewport: Int,
): ClosedFloatingPointRange<Float> {
    val half = (viewport / total / 2f).coerceAtMost(PAGE_CENTER)
    return half..(1f - half)
}

private fun FixedReaderEntry.outside(bounds: PageBounds): Boolean {
    val originalX = x
    val originalY = y
    if (originalX == null || originalY == null) return false
    return originalX !in bounds.left..bounds.right || originalY !in bounds.top..bounds.bottom
}
