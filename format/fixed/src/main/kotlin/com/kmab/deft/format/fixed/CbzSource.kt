package com.kmab.deft.format.fixed

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.Size
import com.kmab.deft.core.model.ExtractedMetadata
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlin.math.ceil
import kotlin.math.floor

internal class CbzSource private constructor(
    private val archive: ZipFile,
    private val pages: List<ZipEntry>,
    private val comic: Map<String, String>,
) : PageSource {
    override val pageCount = pages.size
    override val rightToLeft = comic["Manga"].equals("YesAndRightToLeft", ignoreCase = true)

    @Synchronized
    override fun size(page: Int): Size {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        archive.getInputStream(pages[page]).use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("This comic page is damaged.")
        return Size(bounds.outWidth, bounds.outHeight)
    }

    @Synchronized
    @Suppress("DEPRECATION")
    override fun render(
        page: Int,
        target: Bitmap,
        region: RectF,
    ) {
        val entry = pages[page]
        if (entry.size !in 1..MAX_PAGE_BYTES) throw IOException("This comic page is too large to decode.")
        val dimensions = size(page)
        val rect = region.pixels(dimensions.width, dimensions.height)
        val reduction = minOf(rect.width() / target.width, rect.height() / target.height).coerceAtLeast(1)
        val sample = Integer.highestOneBit(reduction)
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val sampledPixels = dimensions.width.toLong() * dimensions.height / sample / sample
        archive.getInputStream(entry).use { input ->
            if (sampledPixels <= SMALL_IMAGE_PIXELS) {
                val image =
                    BitmapFactory.decodeStream(input, null, options) ?: throw IOException("This comic page is damaged.")
                draw(target, image, region.pixels(image.width, image.height))
            } else {
                val decoder =
                    BitmapRegionDecoder.newInstance(input, false)
                        ?: throw IOException("This comic page could not be decoded.")
                try {
                    val tile =
                        decoder.decodeRegion(rect, options)
                            ?: throw IOException("This comic page could not be rendered.")
                    draw(target, tile, null)
                } finally {
                    decoder.recycle()
                }
            }
        }
    }

    private fun RectF.pixels(
        width: Int,
        height: Int,
    ): Rect =
        Rect(
            floor(left * width).toInt().coerceIn(0, width - 1),
            floor(top * height).toInt().coerceIn(0, height - 1),
            ceil(right * width).toInt().coerceIn(1, width),
            ceil(bottom * height).toInt().coerceIn(1, height),
        )

    private fun draw(
        target: Bitmap,
        image: Bitmap,
        source: Rect?,
    ) {
        try {
            target.eraseColor(Color.WHITE)
            Canvas(
                target,
            ).drawBitmap(image, source, Rect(0, 0, target.width, target.height), Paint(Paint.FILTER_BITMAP_FLAG))
        } finally {
            image.recycle()
        }
    }

    override fun metadata(): ExtractedMetadata {
        val isbn = comic["GTIN"]?.filter(Char::isDigit)
        return ExtractedMetadata.EMPTY.copy(
            title = comic["Title"],
            authors =
                comic["Writer"]
                    .orEmpty()
                    .split(',')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() },
            seriesName = comic["Series"],
            seriesIndex = comic["Number"]?.toDoubleOrNull(),
            language = comic["LanguageISO"],
            publisher = comic["Publisher"],
            publishedDate =
                listOfNotNull(
                    comic["Year"],
                    comic["Month"]?.padStart(2, '0'),
                    comic["Day"]?.padStart(2, '0'),
                ).joinToString("-").ifEmpty {
                    null
                },
            description = comic["Summary"],
            isbn13 = isbn?.takeIf { it.length == ISBN13_LENGTH },
            pageCount = pageCount,
        )
    }

    @Synchronized
    override fun close() = archive.close()

    companion object {
        private const val SMALL_IMAGE_PIXELS = 1_000_000L
        private const val ISBN13_LENGTH = 13
        private const val MAX_PAGE_BYTES = 128L * 1024 * 1024
        private val formats = setOf("jpg", "jpeg", "png", "webp")

        @Suppress("TooGenericExceptionCaught") // Release the ZipFile on every failure before ownership transfers.
        fun open(file: File): CbzSource {
            val archive = ZipFile(file)
            try {
                val entries =
                    archive
                        .entries()
                        .asSequence()
                        .filterNot {
                            it.isDirectory ||
                                it.name.startsWith("__MACOSX/")
                        }.toList()
                val pages =
                    entries
                        .filter { it.name.substringAfterLast('.').lowercase() in formats }
                        .sortedWith { a, b -> naturalPageOrder(a.name, b.name) }
                if (pages.isEmpty()) throw IOException("This comic contains no supported page images.")
                val info = entries.firstOrNull { it.name.substringAfterLast('/').equals("ComicInfo.xml", true) }
                return CbzSource(archive, pages, info?.let { comicInfo(archive, it) }.orEmpty())
            } catch (error: Throwable) {
                archive.close()
                throw error
            }
        }
    }
}
