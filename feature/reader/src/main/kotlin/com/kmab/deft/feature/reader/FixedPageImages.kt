package com.kmab.deft.feature.reader

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import com.kmab.deft.format.fixed.PageSource
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

internal data class FixedTile(
    val page: Int,
    val level: Int,
    val x: Int,
    val y: Int,
)

internal data class FixedRequest(
    val tile: FixedTile,
    val region: RectF,
    val width: Int,
    val height: Int,
)

internal data class FixedPreview(
    val dimensions: FixedDimensions,
    val label: String?,
    val bitmap: Bitmap,
)

private const val CACHE_BYTES = 24 * 1024 * 1024
private const val PREVIEW_EDGE = 448
private const val CACHE_PARTITIONS = 3
internal const val ARGB_BYTES = 4
private const val MIN_INK_OPACITY = 64
private const val PAPER_THRESHOLD = 232
private const val CROP_MARGIN = .012

/** All mutable caches belong to the UI thread. Only visible pages queue work on the decoder. */
internal class FixedPageImages(
    private val source: PageSource,
    budgetBytes: Int = CACHE_BYTES,
    private val changed: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    val detailBudget = budgetBytes - budgetBytes / CACHE_PARTITIONS
    private var previewAllowance = budgetBytes / CACHE_PARTITIONS
    private var previewEdge = PREVIEW_EDGE
    private val previews =
        object : LruCache<Int, FixedPreview>(budgetBytes / CACHE_PARTITIONS) {
            override fun sizeOf(
                key: Int,
                value: FixedPreview,
            ) = value.bitmap.allocationByteCount
        }
    private val tiles =
        object : LruCache<FixedTile, Bitmap>(detailBudget) {
            override fun sizeOf(
                key: FixedTile,
                value: Bitmap,
            ) = value.allocationByteCount
        }
    private val dimensions = mutableMapOf<Int, FixedDimensions>()
    private val failed = mutableSetOf<Int>()
    private var requests = linkedMapOf<FixedTile, FixedRequest>()
    private var busy = false
    private var closed = false

    fun dimensions(page: Int) = dimensions[page]

    fun preview(page: Int): FixedPreview? = previews.get(page)

    fun tile(key: FixedTile): Bitmap? = tiles.get(key)

    fun failed(page: Int) = page in failed

    fun retry(page: Int) {
        failed.remove(page)
        changed()
    }

    fun request(visible: LinkedHashMap<FixedTile, FixedRequest>) {
        var remainingBytes = detailBudget
        requests = linkedMapOf()
        var pageCount = 0
        for ((id, request) in visible) {
            if (id.level == 0) {
                pageCount++
                requests[id] = request
            } else {
                val bytes = ARGB_BYTES * request.width * request.height
                if (bytes <= remainingBytes) {
                    requests[id] = request
                    remainingBytes -= bytes
                }
            }
        }
        previewAllowance = previews.maxSize() / pageCount.coerceAtLeast(1)
        previewEdge = sqrt(previewAllowance.toDouble() / ARGB_BYTES).toInt().coerceIn(1, PREVIEW_EDGE)
        dispatch()
    }

    fun close() {
        closed = true
        requests.clear()
        worker.shutdownNow()
        previews.evictAll()
        tiles.evictAll()
    }

    private fun dispatch() {
        if (closed || busy) return
        val next = nextRequest() ?: return
        val edge = previewEdge
        val known = dimensions[next.tile.page]
        busy = true
        worker.execute {
            val page = next.tile.page
            var thumbnail: FixedPreview? = null
            var image: Bitmap? = null
            try {
                if (next.tile.level == 0) {
                    thumbnail = source.loadPreview(page, edge, known)
                } else {
                    image = Bitmap.createBitmap(next.width, next.height, Bitmap.Config.ARGB_8888)
                    source.render(page, image, next.region)
                }
            } catch (_: Exception) {
                image = null
            }
            val result = thumbnail
            val detail = image
            main.post {
                if (!closed) {
                    accept(next.tile, result, detail)
                    busy = false
                    changed()
                    dispatch()
                }
            }
        }
    }

    private fun nextRequest(): FixedRequest? {
        val thumbnail =
            requests.values.firstOrNull { request ->
                val id = request.tile
                if (id.level != 0 || id.page in failed) return@firstOrNull false
                val image = preview(id.page)
                image == null || image.bitmap.allocationByteCount > previewAllowance
            }
        return thumbnail ?: requests.values.firstOrNull {
            val id = it.tile
            id.level != 0 && id.page !in failed && tile(id) == null
        }
    }

    private fun accept(
        key: FixedTile,
        thumbnail: FixedPreview?,
        detail: Bitmap?,
    ) {
        if (key !in requests) return
        when {
            thumbnail != null -> {
                val bytes = thumbnail.bitmap.allocationByteCount
                if (bytes <= previewAllowance) {
                    previews.putVisible(key.page, thumbnail, bytes) { FixedTile(it, 0, 0, 0) in requests }
                    dimensions[key.page] = thumbnail.dimensions
                }
            }
            detail != null -> tiles.putVisible(key, detail, detail.allocationByteCount) { it in requests }
            else -> failed.add(key.page)
        }
    }
}

private fun PageSource.loadPreview(
    page: Int,
    edge: Int,
    known: FixedDimensions?,
): FixedPreview {
    val size = size(page)
    require(size.width > 0 && size.height > 0)
    val factor = edge.toDouble() / maxOf(size.width, size.height)
    val bitmap =
        Bitmap.createBitmap(
            (size.width * factor).roundToInt().coerceAtLeast(1),
            (size.height * factor).roundToInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888,
        )
    render(page, bitmap, RectF(0f, 0f, 1f, 1f))
    val physical = known ?: FixedDimensions(size.width, size.height, contentBounds(bitmap))
    return FixedPreview(physical, safeLabel(page), bitmap)
}

/** Keep the current visible working set resident before making room from neighboring pages. */
private inline fun <K : Any, V : Any> LruCache<K, V>.putVisible(
    key: K,
    value: V,
    bytes: Int,
    visible: (K) -> Boolean,
) {
    remove(key)
    if (size() + bytes > maxSize()) {
        for (candidate in snapshot().keys) {
            if (!visible(candidate)) remove(candidate)
            if (size() + bytes <= maxSize()) break
        }
    }
    put(key, value)
}

/** Ignore near-white paper, retain a small safety margin, and leave blank sheets alone. */
private fun contentBounds(bitmap: Bitmap): PageBounds {
    var xMin = bitmap.width
    var yMin = bitmap.height
    var xMax = -1
    var yMax = -1
    val pixels = IntArray(bitmap.width)
    for (y in 0 until bitmap.height) {
        bitmap.getPixels(pixels, 0, bitmap.width, 0, y, bitmap.width, 1)
        for (x in pixels.indices) {
            val pixel = pixels[x]
            val darkest = minOf(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
            if (Color.alpha(pixel) > MIN_INK_OPACITY && darkest < PAPER_THRESHOLD) {
                xMin = minOf(xMin, x)
                xMax = maxOf(xMax, x)
                yMin = minOf(yMin, y)
                yMax = maxOf(yMax, y)
            }
        }
    }
    if (xMax < xMin || yMax < yMin) return PageBounds()
    val pad = ceil(minOf(bitmap.width, bitmap.height) * CROP_MARGIN).toInt()
    return PageBounds(
        (xMin - pad).coerceAtLeast(0).toFloat() / bitmap.width,
        (yMin - pad).coerceAtLeast(0).toFloat() / bitmap.height,
        (xMax + pad + 1).coerceAtMost(bitmap.width).toFloat() / bitmap.width,
        (yMax + pad + 1).coerceAtMost(bitmap.height).toFloat() / bitmap.height,
    )
}
