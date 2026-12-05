package com.kmab.deft.feature.reader

import android.graphics.PointF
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
    val stripHorizontal get() = prefs.continuous && prefs.horizontal
    val scrollSpan get() = if (stripHorizontal) width.toFloat() else height.toFloat()
    val reversedStrip get() = stripHorizontal && prefs.rtl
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
        val x = constrainAxis(crop.relativeX(p.centerX), extent.width, width, stripHorizontal, reversedStrip)
        val y = constrainAxis(crop.relativeY(p.centerY), extent.height, height, prefs.continuous && !stripHorizontal)
        position = p.copy(centerX = crop.originalX(x), centerY = crop.originalY(y))
    }

    fun move(
        dx: Float,
        dy: Float,
    ) {
        val p = position
        val crop = dims(p.page).crop
        val size = extent(p.page)
        val x = crop.relativeX(p.centerX) + dx / size.width
        val y = crop.relativeY(p.centerY) + dy / size.height
        if (prefs.continuous) {
            val distance = if (stripHorizontal) readingFraction(x) * size.width else y * size.height
            val axis = PageAxis(p.page, distance + gapOffset).rebase(count, gap) { axisLength(it) }
            val length = axisLength(axis.page)
            gapOffset = (axis.offset - length).coerceIn(0f, gap)
            val center = (axis.offset / length).coerceIn(0f, 1f)
            val targetCrop = dims(axis.page).crop
            position =
                p.copy(
                    page = axis.page,
                    centerX =
                        if (stripHorizontal) {
                            targetCrop.originalX(readingFraction(center))
                        } else {
                            crop.originalX(x.coerceIn(0f, 1f))
                        },
                    centerY = if (stripHorizontal) crop.originalY(y.coerceIn(0f, 1f)) else targetCrop.originalY(center),
                )
        } else {
            position =
                p.copy(centerX = crop.originalX(x.coerceIn(0f, 1f)), centerY = crop.originalY(y.coerceIn(0f, 1f)))
        }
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
        val horizontalGap = if (reversedStrip) -gapOffset else gapOffset
        val xGap = if (stripHorizontal) horizontalGap else 0f
        val yGap = if (stripHorizontal) 0f else gapOffset
        val left = width / 2f - extent.width * crop.relativeX(p.centerX) - xGap
        val top = height / 2f - extent.height * crop.relativeY(p.centerY) - yGap
        return RectF(left, top, left + extent.width, top + extent.height)
    }
}

private fun FixedViewport.constrainAxis(
    center: Float,
    length: Float,
    viewport: Int,
    continuous: Boolean,
    reverse: Boolean = false,
): Float {
    val range = limits(length, viewport)
    val first = if (reverse) count - 1 else 0
    val last = if (reverse) 0 else count - 1
    val low = if (continuous && position.page != first) 0f else range.start
    val high = if (continuous && position.page != last) 1f else range.endInclusive
    return center.coerceIn(low, high)
}

private fun FixedViewport.axisLength(page: Int) = extent(page).let { if (stripHorizontal) it.width else it.height }

private fun FixedViewport.readingFraction(x: Float) = if (reversedStrip) 1f - x else x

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
        if ((before && edge <= 0f) || (!before && edge >= scrollSpan)) break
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
    val x = crop.relativeX(position.centerX).coerceIn(limits(size.width, width))
    val y = crop.relativeY(position.centerY).coerceIn(limits(size.height, height))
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
    if (!prefs.continuous || !prefs.animateScroll || step !in -1..1 || position.zoom != destination.zoom) return null
    val current = currentRect()
    val before = (step < 0) != reversedStrip
    val rect = if (step == 0) current else neighboringRect(destination.page, stripEdge(current, before), before)
    val crop = dims(destination.page).crop
    return PointF(
        rect.left + crop.relativeX(destination.centerX) * rect.width() - width / 2f,
        rect.top + crop.relativeY(destination.centerY) * rect.height() - height / 2f,
    )
}

internal fun FixedViewport.advanceAutomatically(distance: Float): Boolean {
    if (position.page == count - 1 && (!prefs.continuous || atStripEnd())) return false
    when {
        !prefs.continuous -> set(target(position.page + 1))
        stripHorizontal -> move(if (reversedStrip) -distance else distance, 0f)
        else -> move(0f, distance)
    }
    return true
}

private fun FixedViewport.atStripEnd(): Boolean {
    if (stripHorizontal) return atHorizontalEdge(if (reversedStrip) -1 else 1)
    val center = dims(position.page).crop.relativeY(position.centerY)
    return center >= limits(extent(position.page).height, height).endInclusive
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
