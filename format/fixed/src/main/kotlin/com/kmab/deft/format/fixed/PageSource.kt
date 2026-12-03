package com.kmab.deft.format.fixed

import android.graphics.Bitmap
import android.graphics.RectF
import android.util.Size
import com.kmab.deft.core.model.ExtractedMetadata
import java.io.Closeable
import java.io.IOException

data class OutlineEntry(
    val title: String,
    val page: Int,
    val depth: Int = 0,
)

class PasswordRequiredException : IOException("Enter the document password")

/** Zero-based physical pages. Calls run off the UI thread; the source serializes native access. */
interface PageSource : Closeable {
    val pageCount: Int
    val rightToLeft: Boolean get() = false
    val outline: List<OutlineEntry> get() = emptyList()

    fun label(page: Int): String? = null

    fun size(page: Int): Size

    /** Draw the normalized original-page region into the entire caller-owned ARGB bitmap. */
    fun render(
        page: Int,
        target: Bitmap,
        region: RectF,
    )

    fun metadata(): ExtractedMetadata
}
