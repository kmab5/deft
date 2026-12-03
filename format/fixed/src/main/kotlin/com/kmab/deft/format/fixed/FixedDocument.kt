package com.kmab.deft.format.fixed

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.net.Uri
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.ExtractedMetadata
import com.kmab.deft.core.model.MetadataExtractor
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

// Each acquisition transfers ownership on success and cleans up before rethrowing any failed open.
@Suppress("TooGenericExceptionCaught")
object FixedDocument {
    private val initialized = mutableSetOf<File>()

    /** Both SAF reads and WorkManager scans run in the app process. Sweep once before its first new spool. */
    @Synchronized
    private fun stagingDirectory(cache: File): File {
        val directory = File(cache, "fixed-pages")
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot prepare the document cache.")
        if (initialized.add(directory)) {
            directory
                .listFiles { file -> file.name.startsWith("deft-page-") && file.extension == "tmp" }
                ?.forEach { it.delete() }
        }
        return directory
    }

    fun open(
        context: Context,
        uri: Uri,
        format: BookFormat,
        password: String? = null,
    ): PageSource =
        stageAndOpen(context.cacheDir, format, password) { file ->
            // A SAF grant authorizes the provider stream. Reopening its descriptor as a path can be denied.
            val input =
                context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot read the selected document.")
            input.use { copyDocument(it, file, format) }
        }

    internal fun stageAndOpen(
        directory: File,
        input: InputStream,
        format: BookFormat,
    ): PageSource = stageAndOpen(directory, format, null) { file -> copyDocument(input, file, format) }

    private fun copyDocument(
        input: InputStream,
        file: File,
        format: BookFormat,
    ) {
        if (format == BookFormat.PDF) {
            copyPdfInput(input, file)
        } else {
            file.outputStream().use { input.copyTo(it) }
        }
    }

    private fun stageAndOpen(
        directory: File,
        format: BookFormat,
        password: String?,
        stage: (File) -> Unit,
    ): PageSource {
        val file = File.createTempFile("deft-page-", ".tmp", stagingDirectory(directory))
        try {
            stage(file)
            return owned(openFile(file, format, password)) { file.delete() }
        } catch (error: Throwable) {
            file.delete()
            throw error
        }
    }

    private fun openFile(
        file: File,
        format: BookFormat,
        password: String?,
    ): PageSource =
        when (format) {
            BookFormat.CBZ -> CbzSource.open(file)
            BookFormat.PDF ->
                try {
                    NativePageSource.open(file, format, password)
                } catch (error: IOException) {
                    if (error.message != "Could not open PDF") throw error
                    val detail =
                        pdfFailureDetail(file) ?: "The PDF could not be decoded. Try another copy."
                    throw IOException(detail, error)
                }
            BookFormat.DJVU -> NativePageSource.open(file, format, password)
            else -> throw IOException("This document has no fixed-layout reader.")
        }

    private fun owned(
        source: PageSource,
        cleanup: () -> Unit,
    ): PageSource =
        object : PageSource by source {
            override fun close() {
                try {
                    source.close()
                } finally {
                    cleanup()
                }
            }
        }
}

class FixedMetadataExtractor(
    private val directory: File,
) : MetadataExtractor {
    override val formats = setOf(BookFormat.PDF, BookFormat.DJVU, BookFormat.CBZ)

    override fun extract(
        input: InputStream,
        fileName: String,
    ): ExtractedMetadata {
        val format = BookFormat.fromFileName(fileName) ?: throw IOException("Unknown document format.")
        val opened =
            try {
                FixedDocument.stageAndOpen(directory, input, format)
            } catch (_: ProtectedDocumentException) {
                return ExtractedMetadata.EMPTY.copy(drmProtected = true)
            }
        return opened.use { source ->
            val metadata = source.metadata()
            metadata.copy(pageCount = source.pageCount, coverImage = cover(source))
        }
    }

    private fun cover(source: PageSource): ByteArray? =
        try {
            val size = source.size(0)
            val ratio = COVER_EDGE / maxOf(size.width, size.height).coerceAtLeast(1)
            val bitmap =
                Bitmap.createBitmap(
                    (size.width * ratio).toInt().coerceAtLeast(1),
                    (size.height * ratio).toInt().coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888,
                )
            try {
                source.render(0, bitmap, RectF(0f, 0f, 1f, 1f))
                ByteArrayOutputStream().use { bytes ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, COVER_QUALITY, bytes)
                    bytes.toByteArray()
                }
            } finally {
                bitmap.recycle()
            }
        } catch (_: IOException) {
            null
        }
}

private const val COVER_EDGE = 384.0
private const val COVER_QUALITY = 82
