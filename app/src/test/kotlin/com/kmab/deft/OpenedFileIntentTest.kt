package com.kmab.deft

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OpenedFileIntentTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val book = Uri.parse("content://com.example.files/document/42")

    private fun view(
        uri: Uri,
        type: String? = null,
    ) = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)

    @Test fun contentViewIsARequestWithItsType() {
        val request = OpenedFileIntent.request(view(book, "application/epub+zip"))
        assertEquals(OpenedFileRequest(book, "application/epub+zip"), request)
    }

    @Test fun httpsLinkIsLeftToTheNormalStart() {
        val link = view(Uri.parse("https://kmab5.github.io/deft/"))
        assertNull(OpenedFileIntent.request(link))
        assertNull(OpenedFileIntent.pending(link, null))
        assertNull(OpenedFileIntent.pending(view(Uri.parse("file:///sdcard/Book.epub")), null))
        assertNull(OpenedFileIntent.pending(Intent(Intent.ACTION_MAIN), null))
    }

    @Test fun redeliveredIntentIsNotHandledTwice() {
        val intent = view(book)
        assertNotNull(OpenedFileIntent.pending(intent, null))
        // Rotation or process death restores the same intent together with saved state.
        assertNull(OpenedFileIntent.pending(intent, Bundle()))
        val fromRecents = view(book).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        assertNull(OpenedFileIntent.pending(fromRecents, null))
        OpenedFileIntent.markHandled(intent)
        assertNull(OpenedFileIntent.pending(intent, null))
    }

    @Test fun forwardingMovesTheFileAndItsReadGrantIntoTheLibraryTask() {
        val source =
            view(book, "application/pdf").addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
            )
        val forwarded = OpenedFileIntent.forward(context, source)
        assertEquals(MainActivity::class.java.name, forwarded.component?.className)
        assertEquals(book, forwarded.data)
        assertEquals("application/pdf", forwarded.type)
        val required =
            listOf(
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
                Intent.FLAG_ACTIVITY_NEW_TASK,
                Intent.FLAG_ACTIVITY_CLEAR_TOP,
                Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
        for (flag in required) assertEquals(flag, forwarded.flags and flag)
        assertEquals(0, forwarded.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }

    @Test fun siteLinksResolveToDeftAndResumeItWithoutClearingAnOpenBook() {
        val packages = context.packageManager
        val site = "https://kmab5.github.io"
        val links = listOf("$site/deft", "$site/deft/", "$site/deft/#reader")
        for (link in links) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link)).addCategory(Intent.CATEGORY_BROWSABLE)
            val handlers = packages.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            assertTrue(link, handlers.any { it.activityInfo.name == OpenWithActivity::class.java.name })
        }
        val others = listOf("$site/deft-social/", "$site/", "http://kmab5.github.io/deft/")
        for (other in others) {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(other)).addCategory(Intent.CATEGORY_BROWSABLE)
            val handlers = packages.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            assertTrue(other, handlers.none { it.activityInfo.packageName == context.packageName })
        }
        val link = Intent(Intent.ACTION_VIEW, Uri.parse("$site/deft/"))
        val forwarded = OpenedFileIntent.forward(context, link)
        assertEquals(MainActivity::class.java.name, forwarded.component?.className)
        assertEquals(Intent.ACTION_MAIN, forwarded.action)
        assertNull(forwarded.data)
        assertEquals(0, forwarded.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP)
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, forwarded.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test fun everySupportedBookTypeResolvesToDeftForContentOnly() {
        val packages = context.packageManager
        for (type in BOOK_TYPES) {
            val intent = view(book, type).addCategory(Intent.CATEGORY_BROWSABLE)
            val handlers = packages.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            assertTrue(type, handlers.any { it.activityInfo.name == OpenWithActivity::class.java.name })
            val file = view(Uri.parse("file:///sdcard/book"), type)
            assertTrue(
                type,
                packages
                    .queryIntentActivities(file, PackageManager.MATCH_DEFAULT_ONLY)
                    .none { it.activityInfo.packageName == context.packageName },
            )
        }
        val image = view(book, "image/jpeg")
        assertTrue(
            packages
                .queryIntentActivities(image, PackageManager.MATCH_DEFAULT_ONLY)
                .none { it.activityInfo.packageName == context.packageName },
        )
    }

    private companion object {
        val BOOK_TYPES =
            listOf(
                "application/epub+zip",
                "application/pdf",
                "image/vnd.djvu",
                "image/x-djvu",
                "image/djvu",
                "application/x-cbz",
                "application/vnd.comicbook+zip",
                "application/x-mobipocket-ebook",
                "application/vnd.amazon.ebook",
                "application/vnd.amazon.mobi8-ebook",
                "application/x-mobi8-ebook",
                "application/x-fictionbook+xml",
                "application/x-fictionbook",
                "text/x-fb2+xml",
                "text/plain",
                "application/octet-stream",
                "application/zip",
                "application/x-zip-compressed",
            )
    }
}
