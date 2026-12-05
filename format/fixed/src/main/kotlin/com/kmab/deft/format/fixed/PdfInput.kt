package com.kmab.deft.format.fixed

import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.util.zip.GZIPInputStream

private const val GZIP_FIRST = 0x1f
private const val GZIP_SECOND = 0x8b
private const val MAX_EXPANDED_BYTES = 1024L * 1024 * 1024
private const val CACHE_RESERVE = 32L * 1024 * 1024
private const val HEADER_BYTES = 1024

internal fun copyPdfInput(
    input: InputStream,
    staged: File,
    expansionLimit: Long = minOf(MAX_EXPANDED_BYTES, staged.absoluteFile.parentFile.usableSpace - CACHE_RESERVE),
) {
    val source = input.buffered()
    source.mark(2)
    val wrapped = source.read() == GZIP_FIRST && source.read() == GZIP_SECOND
    source.reset()
    staged.outputStream().use { output ->
        if (wrapped) {
            // End the inflater without closing the stream owned by the scanner or SAF caller.
            val borrowed =
                object : FilterInputStream(source) {
                    override fun close() = Unit
                }
            GZIPInputStream(borrowed).use { it.copyWithinBudget(output, expansionLimit) }
        } else {
            source.copyTo(output)
        }
    }
}

private fun InputStream.copyWithinBudget(
    output: OutputStream,
    budget: Long,
) {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var remaining = budget
    while (true) {
        val count = read(buffer)
        if (count < 0) return
        if (count > remaining) throw IOException("The compressed PDF exceeds the available cache budget.")
        output.write(buffer, 0, count)
        remaining -= count
    }
}

/** Inspect small samples only after PDFium has tried its own recovery on the complete file. */
internal fun pdfFailureDetail(file: File): String? =
    RandomAccessFile(file, "r").use { source ->
        val bytes = ByteArray(minOf(source.length(), HEADER_BYTES.toLong()).toInt())
        source.readFully(bytes)
        val header = bytes.toString(Charsets.ISO_8859_1).trimStart()
        source.seek(source.length() - bytes.size)
        source.readFully(bytes)
        when {
            header.startsWith("<!doctype html", ignoreCase = true) || header.startsWith("<html", ignoreCase = true) ->
                "This file contains HTML. Open it in a browser and choose Print → Save as PDF."
            header.contains("%PDF-") && !bytes.toString(Charsets.ISO_8859_1).contains("%%EOF") ->
                "The PDF is damaged or incomplete. Try another copy."
            else -> null
        }
    }
