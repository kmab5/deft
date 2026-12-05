package com.kmab.deft.feature.reader

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt

private const val TILE_EDGE = 512
private const val MAX_LOGICAL_AXIS = 1 shl 24

@Suppress("MagicNumber") // Standard RGBA inversion matrix.
private val invert =
    ColorMatrixColorFilter(
        floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f),
    )

internal data class FixedVisiblePage(
    val page: Int,
    val full: RectF,
    val clip: RectF,
)

/** Include every visible tile when choosing a level, including clipped tiles on neighboring pages. */
internal fun fixedFrameDetails(
    pages: List<FixedVisiblePage>,
    budget: Int,
): List<FixedRequest> {
    var reduction = 0
    while (true) {
        val requests = pages.flatMap { it.details(reduction) }
        val bytes = requests.sumOf { it.width.toLong() * it.height * ARGB_BYTES }
        if (bytes <= budget || requests.all { it.tile.level == 1 }) return requests
        reduction++
    }
}

private fun FixedVisiblePage.details(reduction: Int): List<FixedRequest> {
    val longest = maxOf(full.width(), full.height()).toDouble()
    val level = (ceil(2 * log2(longest.coerceAtLeast(1.0))).toInt() - reduction).coerceAtLeast(0)
    val factor = 2.0.pow(level / 2.0) / longest
    val w = (full.width() * factor).roundToInt().coerceIn(1, MAX_LOGICAL_AXIS)
    val h = (full.height() * factor).roundToInt().coerceIn(1, MAX_LOGICAL_AXIS)
    val xs = tileRange(clip.left, clip.right, full.left, full.width(), w)
    val ys = tileRange(clip.top, clip.bottom, full.top, full.height(), h)
    return buildList {
        for (y in ys) {
            for (x in xs) {
                val left = x * TILE_EDGE
                val top = y * TILE_EDGE
                val right = minOf(w, left + TILE_EDGE)
                val bottom = minOf(h, top + TILE_EDGE)
                val region = RectF(left.toFloat() / w, top.toFloat() / h, right.toFloat() / w, bottom.toFloat() / h)
                add(FixedRequest(FixedTile(page, level + 1, x, y), region, right - left, bottom - top))
            }
        }
    }
}

private fun tileRange(
    start: Float,
    end: Float,
    origin: Float,
    span: Float,
    pixels: Int,
): IntRange {
    val first = floor((start - origin) / span * pixels / TILE_EDGE).toInt()
    val last = ceil((end - origin) / span * pixels / TILE_EDGE).toInt() - 1
    val maximum = (pixels - 1) / TILE_EDGE
    return first.coerceIn(0, maximum)..last.coerceIn(0, maximum)
}

internal class FixedPageTiles(
    private val images: FixedPageImages,
) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val paper = Paint()

    fun drawFrame(
        canvas: Canvas,
        bounds: Map<Int, RectF>,
        crop: (Int) -> PageBounds,
        inverted: Boolean,
    ) {
        val requests = linkedMapOf<FixedTile, FixedRequest>()
        val visible = mutableMapOf<Int, FixedVisiblePage>()
        paint.colorFilter = if (inverted) invert else null
        paper.color = if (inverted) Color.BLACK else Color.WHITE
        for ((page, rect) in bounds) {
            val clip = RectF(rect)
            if (!clip.intersect(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat())) continue
            canvas.drawRect(rect, paper)
            val id = FixedTile(page, 0, 0, 0)
            requests[id] = FixedRequest(id, RectF(), 0, 0)
            images.preview(page)?.let { preview ->
                val full = rect.fullPage(crop(page))
                canvas.save()
                canvas.clipRect(clip)
                canvas.drawBitmap(preview.bitmap, null, full, paint)
                canvas.restore()
                visible[page] = FixedVisiblePage(page, full, clip)
            }
        }
        for (request in fixedFrameDetails(visible.values.toList(), images.detailBudget)) {
            requests[request.tile] = request
            val bitmap = images.tile(request.tile) ?: continue
            val page = visible.getValue(request.tile.page)
            canvas.save()
            canvas.clipRect(page.clip)
            canvas.drawBitmap(bitmap, null, page.full.region(request.region), paint)
            canvas.restore()
        }
        images.request(requests)
    }
}

private fun RectF.fullPage(crop: PageBounds): RectF {
    val w = width() / (crop.right - crop.left)
    val h = height() / (crop.bottom - crop.top)
    return RectF(left - w * crop.left, top - h * crop.top, left + w * (1 - crop.left), top + h * (1 - crop.top))
}

private fun RectF.region(region: RectF) =
    RectF(
        left + region.left * width(),
        top + region.top * height(),
        left + region.right * width(),
        top + region.bottom * height(),
    )
