package com.kmab.deft.format.fixed

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CbzSourceTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun rendersInNaturalOrderAndPreservesDamagedPhysicalPage() {
        val archive = temp.newFile("comic.cbz")
        javaClass.getResourceAsStream("/striped.cbz")!!.use { data -> archive.outputStream().use { data.copyTo(it) } }
        CbzSource.open(archive).use { comic ->
            assertEquals(5, comic.pageCount)
            assertEquals("Stripe count", comic.metadata().title)
            assertEquals(listOf("Deft"), comic.metadata().authors)
            assertTrue(comic.rightToLeft)
            val target = Bitmap.createBitmap(32, 48, Bitmap.Config.ARGB_8888)
            try {
                for ((page, color) in listOf(
                    Color.rgb(55, 98, 142),
                    Color.rgb(164, 68, 61),
                    Color.rgb(39, 119, 78),
                ).withIndex()) {
                    comic.render(page, target, RectF(0f, 0f, 1f, 1f))
                    assertEquals(color, target.getPixel(1, 1))
                }
                assertThrows(IOException::class.java) { comic.size(3) }
                comic.render(4, target, RectF(.2f, .2f, .25f, .3f))
                assertEquals(Color.WHITE, target.getPixel(15, 24))
            } finally {
                target.recycle()
            }
        }
    }
}
