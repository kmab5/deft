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
import kotlin.math.sqrt

private const val TILE_EDGE = 512
private const val MAX_LOGICAL_AXIS = 1 shl 24

@Suppress("MagicNumber") // Standard RGBA inversion matrix.
private val invert =
    ColorMatrixColorFilter(
        floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f),
    )

/** Draw the preview beneath viewport-sized tiles, capped even when a map page is huge. */
internal class FixedPageTiles(
    private val images: FixedPageImages,
) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val paper = Paint()
    private val visible = RectF()

    @Suppress("LongParameterList") // Visible page and target frame share the same draw pass.
    fun draw(
        canvas: Canvas,
        page: Int,
        rect: RectF,
        crop: PageBounds,
        inverted: Boolean,
        requests: LinkedHashMap<FixedTile, FixedRequest>,
    ) {
        paper.color = if (inverted) Color.BLACK else Color.WHITE
        canvas.drawRect(rect, paper)
        val id = FixedTile(page, 0, 0, 0)
        requests[id] = FixedRequest(id, RectF(), 0, 0)
        val preview = images.preview(page) ?: return
        if (images.failed(page)) return
        val fullWidth = rect.width() / (crop.right - crop.left)
        val fullHeight = rect.height() / (crop.bottom - crop.top)
        val full =
            RectF(
                rect.left - fullWidth * crop.left,
                rect.top - fullHeight * crop.top,
                rect.left + fullWidth * (1f - crop.left),
                rect.top + fullHeight * (1f - crop.top),
            )
        paint.colorFilter = if (inverted) invert else null
        canvas.save()
        canvas.clipRect(rect)
        canvas.drawBitmap(preview.bitmap, null, full, paint)
        visible.set(rect)
        if (visible.intersect(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat())) {
            details(canvas, page, full, requests)
        }
        canvas.restore()
    }

    private fun details(
        canvas: Canvas,
        page: Int,
        full: RectF,
        requests: LinkedHashMap<FixedTile, FixedRequest>,
    ) {
        // Powers of sqrt(2) keep tiles reusable through small pinch and layout changes.
        val longest = maxOf(full.width(), full.height())
        // Leave room for partially clipped border tiles and sqrt(2) LOD rounding on large displays.
        val viewportBytes = canvas.width.toDouble() * canvas.height * ARGB_BYTES
        val density = sqrt(images.detailBudget / (2 * viewportBytes)).coerceAtMost(1.0)
        val level = ceil(2 * log2((longest * density / TILE_EDGE).coerceAtLeast(1.0))).toInt() + 1
        val factor = TILE_EDGE * 2.0.pow((level - 1) / 2.0) / longest
        val w = (full.width() * factor).roundToInt().coerceIn(1, MAX_LOGICAL_AXIS)
        val h = (full.height() * factor).roundToInt().coerceIn(1, MAX_LOGICAL_AXIS)

        fun index(
            value: Float,
            start: Float,
            size: Float,
            pixels: Int,
        ) = floor(((value - start) / size).coerceIn(0f, 1f) * pixels / TILE_EDGE)
            .toInt()
            .coerceIn(0, (pixels - 1) / TILE_EDGE)
        val xs = index(visible.left, full.left, full.width(), w)..index(visible.right, full.left, full.width(), w)
        val ys = index(visible.top, full.top, full.height(), h)..index(visible.bottom, full.top, full.height(), h)
        for (y in ys) {
            for (x in xs) {
                val id = FixedTile(page, level, x, y)
                val left = x * TILE_EDGE
                val top = y * TILE_EDGE
                val right = minOf(w, left + TILE_EDGE)
                val bottom = minOf(h, top + TILE_EDGE)
                val region = RectF(left.toFloat() / w, top.toFloat() / h, right.toFloat() / w, bottom.toFloat() / h)
                requests[id] = FixedRequest(id, region, right - left, bottom - top)
                val bitmap = images.tile(id) ?: continue
                val dest =
                    RectF(
                        full.left + region.left * full.width(),
                        full.top + region.top * full.height(),
                        full.left + region.right * full.width(),
                        full.top + region.bottom * full.height(),
                    )
                canvas.drawBitmap(bitmap, null, dest, paint)
            }
        }
    }
}
