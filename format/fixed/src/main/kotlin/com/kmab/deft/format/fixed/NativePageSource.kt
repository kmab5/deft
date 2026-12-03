package com.kmab.deft.format.fixed

import android.graphics.Bitmap
import android.graphics.RectF
import android.util.Size
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.ExtractedMetadata
import java.io.File
import java.io.IOException

class ProtectedDocumentException : IOException("This document uses unsupported protection")

/** PDFium's document API requires serial access even across different documents. */
class NativePageSource private constructor(
    private var handle: Long,
    override val pageCount: Int,
) : PageSource {
    private fun <T> access(action: (Long) -> T): T =
        synchronized(engineLock) {
            check(handle != 0L) { "Document closed" }
            action(handle)
        }

    override fun size(page: Int): Size =
        access {
            val dimensions = NativeBridge.size(it, page)
            Size(dimensions[0], dimensions[1])
        }

    override fun render(
        page: Int,
        target: Bitmap,
        region: RectF,
    ) {
        require(target.isMutable && target.config == Bitmap.Config.ARGB_8888)
        require(region.left >= 0f && region.top >= 0f && region.right <= 1f && region.bottom <= 1f)
        require(region.width() > 0f && region.height() > 0f)
        access {
            NativeBridge.render(
                it,
                page,
                target,
                floatArrayOf(region.left, region.top, region.right, region.bottom),
            )
        }
    }

    override fun label(page: Int): String? = access { NativeBridge.label(it, page).takeIf(String::isNotBlank) }

    override val outline: List<OutlineEntry> by lazy {
        access { id ->
            NativeBridge.outline(id).asList().chunked(3).map { (depth, page, title) ->
                OutlineEntry(title, page.toInt(), depth.toInt())
            }
        }
    }

    override fun metadata(): ExtractedMetadata =
        access { id ->
            fun field(key: String) = NativeBridge.metadata(id, key).trim().takeIf(String::isNotEmpty)
            val xmp = xmpMetadata(NativeBridge.metadata(id, "XMP"))
            val isbn = field("ISBN")?.replace("-", "")?.replace(" ", "")
            xmp.copy(
                title = xmp.title ?: field("Title"),
                authors = xmp.authors.ifEmpty { listOfNotNull(field("Author")) },
                language = xmp.language ?: field("Language"),
                publisher = xmp.publisher ?: field("Publisher"),
                publishedDate =
                    xmp.publishedDate ?: field(
                        "Date",
                    ) ?: field("CreationDate")?.removePrefix("D:")?.take(4),
                description = xmp.description ?: field("Subject") ?: field("Description"),
                isbn10 = xmp.isbn10 ?: isbn?.takeIf { it.length == 10 },
                isbn13 = xmp.isbn13 ?: isbn?.takeIf { it.length == 13 },
                pageCount = pageCount,
            )
        }

    override fun close() {
        synchronized(engineLock) {
            if (handle != 0L) {
                NativeBridge.close(handle)
                handle = 0L
            }
        }
    }

    companion object {
        private val engineLock = Any()

        fun open(
            file: File,
            format: BookFormat,
            password: String?,
        ): PageSource =
            synchronized(engineLock) {
                require(format == BookFormat.PDF || format == BookFormat.DJVU)
                val handle =
                    NativeBridge.open(
                        file.absolutePath.toByteArray(Charsets.UTF_8),
                        format == BookFormat.PDF,
                        password.orEmpty().toByteArray(Charsets.UTF_8),
                    )
                try {
                    val count = NativeBridge.count(handle)
                    if (count <= 0) throw IOException("This document contains no pages")
                    NativePageSource(handle, count)
                } catch (failure: Throwable) {
                    NativeBridge.close(handle)
                    throw failure
                }
            }
    }
}

internal object NativeBridge {
    init {
        System.loadLibrary("deftpages")
    }

    external fun open(
        path: ByteArray,
        pdf: Boolean,
        password: ByteArray,
    ): Long

    external fun close(handle: Long)

    external fun count(handle: Long): Int

    external fun size(
        handle: Long,
        page: Int,
    ): IntArray

    external fun render(
        handle: Long,
        page: Int,
        target: Bitmap,
        region: FloatArray,
    )

    external fun label(
        handle: Long,
        page: Int,
    ): String

    external fun metadata(
        handle: Long,
        key: String,
    ): String

    external fun outline(handle: Long): Array<String>
}
