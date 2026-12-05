package com.kmab.deft.format.fixed

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.GZIPOutputStream

class PdfInputTest {
    @get:Rule val directory = TemporaryFolder()

    private val pdf = "%PDF-1.4\nstream\n%%EOF\n".toByteArray()

    @Test fun copiesPlainAndGzippedPdfsWithoutChangingDocumentBytes() {
        val staged = directory.newFile()
        copyPdfInput(pdf.inputStream(), staged, 0L)
        assertArrayEquals(pdf, staged.readBytes())
        copyPdfInput(compress(pdf).inputStream(), staged, pdf.size.toLong())
        assertArrayEquals(pdf, staged.readBytes())
    }

    @Test fun rejectsCorruptWrapperAndLimitsExpansionBeforeWritingPastBudget() {
        val staged = directory.newFile()
        val wrapped = compress(pdf)
        assertThrows(IOException::class.java) { copyPdfInput(wrapped.inputStream(), staged, 4L) }
        assertEquals(0L, staged.length())
        assertThrows(IOException::class.java) {
            copyPdfInput(wrapped.copyOf(wrapped.size - 2).inputStream(), staged, pdf.size.toLong())
        }
    }

    @Test fun leavesTheBorrowedScannerStreamOpen() {
        var closed = false
        val input =
            object : ByteArrayInputStream(compress(pdf)) {
                override fun close() {
                    closed = true
                    super.close()
                }
            }
        copyPdfInput(input, directory.newFile())
        assertFalse(closed)
    }

    @Test fun distinguishesWebDownloadsAndIncompletePdfFromAnUnexplainedDecoderFailure() {
        val staged = directory.newFile()
        staged.writeText("   <!DOCTYPE html>\n<html>")
        assertEquals(
            "This file contains HTML. Open it in a browser and choose Print → Save as PDF.",
            pdfFailureDetail(staged),
        )
        staged.writeText("%PDF-1.6\nstream\n")
        assertEquals("The PDF is damaged or incomplete. Try another copy.", pdfFailureDetail(staged))
        staged.writeBytes(pdf)
        assertNull(pdfFailureDetail(staged))
    }

    private fun compress(bytes: ByteArray): ByteArray =
        ByteArrayOutputStream().use { compressed ->
            GZIPOutputStream(compressed).use { it.write(bytes) }
            compressed.toByteArray()
        }
}
