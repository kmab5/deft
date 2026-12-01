package com.kmab.deft.feature.stats

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.IntSize
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

/** Record the complete digest inside its scrolling viewport, including sections below the fold. */
internal fun Modifier.captureYearReview(
    layer: GraphicsLayer,
    recorded: () -> Unit = {},
): Modifier =
    drawWithContent {
        val factor = (MAX_IMAGE_EDGE / maxOf(size.width, size.height)).coerceAtMost(1f)
        val pixels = IntSize((size.width * factor).roundToInt(), (size.height * factor).roundToInt())
        if (pixels.width > 0 && pixels.height > 0) {
            layer.record(size = pixels) {
                scale(factor, pivot = Offset.Zero) { this@drawWithContent.drawContent() }
            }
            if (factor == 1f) drawLayer(layer) else drawContent()
            recorded()
        }
    }

internal suspend fun shareYearReview(
    context: Context,
    layer: GraphicsLayer,
    year: Int,
) {
    val file = exportYearReviewImage(context.cacheDir, layer, year)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.year-review", file)
    context.startActivity(yearReviewChooser(uri))
}

internal suspend fun exportYearReviewImage(
    cache: File,
    layer: GraphicsLayer,
    year: Int,
): File {
    check(layer.size.width > 0 && layer.size.height > 0) { "Review has not been drawn" }
    val image = layer.toImageBitmap().asAndroidBitmap()
    return withContext(Dispatchers.IO) { writeYearReviewImage(cache, image, year) }
}

internal fun writeYearReviewImage(
    cache: File,
    image: Bitmap,
    year: Int,
): File {
    val directory = File(cache, "year-review")
    directory.mkdirs()
    val cutoff = System.currentTimeMillis() - RETENTION_MILLIS
    directory.listFiles()?.filter { it.isFile && it.lastModified() < cutoff }?.forEach { it.delete() }
    val file = File.createTempFile("Deft-$year-", ".png", directory)
    try {
        file.outputStream().buffered().use {
            val encoded = image.compress(Bitmap.CompressFormat.PNG, LOSSLESS_QUALITY, it)
            if (!encoded) throw IOException("Unable to encode PNG")
        }
        return file
    } catch (failure: IOException) {
        file.delete()
        throw failure
    }
}

internal fun yearReviewChooser(uri: Uri): Intent =
    Intent.createChooser(
        Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("Year in review", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        },
        "Share year in review",
    )

private const val MAX_IMAGE_EDGE = 3072f
private const val LOSSLESS_QUALITY = 100
private const val RETENTION_MILLIS = 86_400_000L
