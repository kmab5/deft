package com.kmab.deft.feature.stats

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import com.kmab.deft.tracking.StatsHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class YearReviewShareTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun remainingPagesAreShareableAfterTimeAndFinishesWereReset() {
        val review = StatsHistory(emptyList(), emptyList(), emptyList()).yearInReview(2026)
        assertFalse(review.hasReading())
        assertTrue(review.copy(summary = review.summary.copy(pages = 10)).hasReading())
    }

    @Test fun shareOffersOnlyAnImageWithReadAccess() {
        val uri = Uri.parse("content://com.kmab.deft.year-review/year-review/Deft-2026.png")
        val chooser = yearReviewChooser(uri)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val send = requireNotNull(chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java))
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("image/png", send.type)
        assertEquals(uri, send.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
        assertEquals(uri, send.clipData?.getItemAt(0)?.uri)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, send.flags)
    }

    @Test fun writesWholeLosslessImageAndRetainsPreviousShares() {
        val cache = temp.newFolder()
        val image = Bitmap.createBitmap(12, 30, Bitmap.Config.ARGB_8888)
        image.eraseColor(Color.MAGENTA)
        image.setPixel(0, image.height - 1, Color.BLUE)
        val file = writeYearReviewImage(cache, image, 2026)
        val decoded = BitmapFactory.decodeFile(file.path)
        assertNotNull(decoded)
        assertEquals(30, decoded.height)
        assertEquals(Color.BLUE, decoded.getPixel(0, decoded.height - 1))
        assertEquals("year-review", file.parentFile?.name)
        assertEquals("png", file.extension)
        val next = writeYearReviewImage(cache, image, 2025)
        assertNotEquals(file, next)
        assertTrue(file.length() > 0L)
    }
}
