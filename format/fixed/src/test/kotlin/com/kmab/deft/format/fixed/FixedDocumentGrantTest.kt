package com.kmab.deft.format.fixed

import android.content.Context
import android.net.Uri
import com.kmab.deft.core.model.BookFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FixedDocumentGrantTest {
    @get:Rule val temp = TemporaryFolder()
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val uri = Uri.parse("content://deft-granted-books/document/42")
    private val stagedFiles get() = File(context.cacheDir, "fixed-pages").listFiles().orEmpty()
    private val comic get() = requireNotNull(javaClass.getResourceAsStream("/striped.cbz"))

    @Test fun seekableDocumentOpensThroughItsGrantAndReleasesItsPrivateCopy() {
        val file = temp.newFile()
        comic.use { input -> file.outputStream().use { input.copyTo(it) } }
        verifyGrant(file.inputStream())
        assertTrue(file.isFile)
    }

    @Test fun streamingDocumentOpensThroughItsGrantAndReleasesItsPrivateCopy() {
        verifyGrant(comic)
    }

    @Test fun invalidDocumentClosesItsGrantAndDropsPartialCopy() {
        val stream = grant(byteArrayOf(1, 2).inputStream())
        assertThrows(IOException::class.java) { FixedDocument.open(context, uri, BookFormat.CBZ) }
        assertTrue(stream.closed)
        assertTrue(stagedFiles.isEmpty())
    }

    @Test fun providerCloseFailureDiscardsTheStagedDocument() {
        val stream =
            object : FilterInputStream(comic) {
                override fun close() {
                    super.close()
                    throw IOException("Provider failed to finish the read.")
                }
            }
        shadowOf(context.contentResolver).registerInputStream(uri, stream)
        val error = assertThrows(IOException::class.java) { FixedDocument.open(context, uri, BookFormat.CBZ) }
        assertEquals("Provider failed to finish the read.", error.message)
        assertTrue(stagedFiles.isEmpty())
    }

    private fun verifyGrant(input: InputStream) {
        val stream = grant(input)
        FixedDocument.open(context, uri, BookFormat.CBZ).use { source ->
            assertTrue(stream.closed)
            assertEquals(5, source.pageCount)
            assertEquals(1, stagedFiles.size)
        }
        assertTrue(stagedFiles.isEmpty())
    }

    private fun grant(input: InputStream): GrantStream =
        GrantStream(input).also { shadowOf(context.contentResolver).registerInputStream(uri, it) }

    private class GrantStream(
        input: InputStream,
    ) : FilterInputStream(input) {
        var closed = false
            private set

        override fun close() {
            closed = true
            super.close()
        }
    }
}
