package com.kmab.deft.feature.reader

import com.kmab.deft.core.model.FixedFit

/** Fractions of the original page, independent of display density and orientation. */
internal data class PageBounds(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
) {
    fun originalX(fraction: Float) = left + fraction * (right - left)

    fun originalY(fraction: Float) = top + fraction * (bottom - top)

    fun relativeX(original: Float) = (original - left) / (right - left)

    fun relativeY(original: Float) = (original - top) / (bottom - top)
}

internal data class PageExtent(
    val width: Float,
    val height: Float,
)

internal data class FixedDimensions(
    val width: Int,
    val height: Int,
    val crop: PageBounds = PageBounds(),
) {
    fun display(
        viewWidth: Int,
        viewHeight: Int,
        fit: FixedFit,
        zoom: Float,
    ): PageExtent {
        val w = width * (crop.right - crop.left)
        val h = height * (crop.bottom - crop.top)
        val fitWidth = viewWidth.coerceAtLeast(1) / w
        val fitHeight = viewHeight.coerceAtLeast(1) / h
        val scale =
            zoom *
                when (fit) {
                    FixedFit.PAGE -> minOf(fitWidth, fitHeight)
                    FixedFit.WIDTH -> fitWidth
                    FixedFit.HEIGHT -> fitHeight
                }
        return PageExtent((w * scale).coerceAtLeast(1f), (h * scale).coerceAtLeast(1f))
    }
}

/** Offset is the distance from this page's leading edge to the viewport center along the reading direction. */
internal data class PageAxis(
    val page: Int,
    val offset: Float,
) {
    fun rebase(
        count: Int,
        gap: Float,
        height: (Int) -> Float,
    ): PageAxis {
        var index = page
        var distance = offset
        while (index < count - 1 && distance >= height(index) + gap) {
            distance -= height(index) + gap
            index++
        }
        while (index > 0 && distance < 0f) {
            index--
            distance += height(index) + gap
        }
        return PageAxis(index, distance)
    }
}
