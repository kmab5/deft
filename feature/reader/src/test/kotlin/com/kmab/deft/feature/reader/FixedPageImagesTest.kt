package com.kmab.deft.feature.reader

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import android.os.Looper
import android.util.Size
import com.kmab.deft.core.model.ExtractedMetadata
import com.kmab.deft.format.fixed.PageSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FixedPageImagesTest {
    @Test fun decoderKeepsDamagedPageAndRetriesItWithoutWalkingTheDocument() {
        val fail = AtomicBoolean(true)
        val renders = CopyOnWriteArrayList<Int>()
        val source =
            object : PageSource {
                override val pageCount = 512

                override fun size(page: Int) = Size(24000, 36000)

                override fun label(page: Int) = "p$page"

                override fun metadata() = ExtractedMetadata.EMPTY

                override fun close() = Unit

                override fun render(
                    page: Int,
                    target: Bitmap,
                    region: RectF,
                ) {
                    check(Looper.myLooper() != Looper.getMainLooper())
                    require(maxOf(target.width, target.height) <= 512)
                    renders.add(page)
                    if (page == 200 && fail.get()) throw IOException("Damaged page")
                    target.eraseColor(Color.WHITE)
                }
            }
        val deck = FixedPageImages(source) {}
        try {
            val current = FixedTile(200, 0, 0, 0)
            val next = FixedTile(201, 0, 0, 0)
            val visible =
                linkedMapOf(
                    current to FixedRequest(current, RectF(), 0, 0),
                    next to FixedRequest(next, RectF(), 0, 0),
                )
            deck.request(visible)
            await { deck.preview(201) != null }
            assertTrue(deck.failed(200))
            assertEquals(listOf(200, 201), renders.toList())
            fail.set(false)
            deck.retry(200)
            deck.request(visible)
            await { deck.preview(200) != null }
            assertFalse(deck.failed(200))
            assertNotNull(deck.dimensions(200))
            assertEquals("p200", deck.preview(200)?.label)
            assertEquals(listOf(200, 201, 200), renders.toList())
        } finally {
            deck.close()
        }
    }

    @Test fun panoramicPagesAndHighResolutionTilesSettleWithinTheViewportBudget() {
        val renders = CopyOnWriteArrayList<Int>()
        val source =
            object : PageSource {
                override val pageCount = 512

                override fun size(page: Int) = Size(16000, 2000)

                override fun metadata() = ExtractedMetadata.EMPTY

                override fun close() = Unit

                override fun render(
                    page: Int,
                    target: Bitmap,
                    region: RectF,
                ) {
                    renders.add(page)
                    target.eraseColor(Color.WHITE)
                }
            }
        val deck = FixedPageImages(source, budgetBytes = 384 * 1024) {}

        fun visible(firstPage: Int): LinkedHashMap<FixedTile, FixedRequest> {
            val result = linkedMapOf<FixedTile, FixedRequest>()
            repeat(24) { offset ->
                val page = firstPage + offset
                val preview = FixedTile(page, 0, 0, 0)
                result[preview] = FixedRequest(preview, RectF(), 0, 0)
                repeat(8) { column ->
                    val tile = FixedTile(page, 3, column, 0)
                    val part = RectF(column / 8f, 0f, (column + 1) / 8f, 1f)
                    result[tile] = FixedRequest(tile, part, 128, 128)
                }
            }
            return result
        }
        try {
            val first = visible(0)
            deck.request(first)
            await { deck.tile(FixedTile(0, 3, 3, 0)) != null }
            repeat(4) { deck.request(first) }
            assertTrue((0 until 24).all { deck.preview(it) != null })
            assertEquals(28, renders.size)
            assertEquals(null, deck.tile(FixedTile(0, 3, 4, 0)))
            // Scrolling down one panel preserves the overlapping 23 previews and replaces the four detail tiles.
            deck.request(visible(1))
            await { deck.tile(FixedTile(1, 3, 3, 0)) != null }
            assertEquals(33, renders.size)
            assertTrue((1..24).all { deck.preview(it) != null })
        } finally {
            deck.close()
        }
    }

    @Test fun everyVisiblePartGetsDetailEvenWhenTheViewportCrossesTwoLargePages() {
        val budget = 16 * 1024 * 1024
        for (offset in listOf(-311, -682, -1045)) {
            val pages =
                (0..1).map { index ->
                    val top = (offset + index * 2048).toFloat()
                    val full = RectF(-230f, top, 1450f, top + 2048)
                    val clip = RectF(full)
                    assertTrue(clip.intersect(0f, 0f, 1080f, 2340f))
                    FixedVisiblePage(index, full, clip)
                }
            val requests = fixedFrameDetails(pages, budget)
            assertTrue(requests.sumOf { it.width * it.height * ARGB_BYTES } <= budget)
            pages.forEach { assertDetailCoverage(it, requests) }
        }
    }

    private fun assertDetailCoverage(
        pageArea: FixedVisiblePage,
        requests: List<FixedRequest>,
    ) {
        val (page, full, clip) = pageArea
        val parts = requests.filter { it.tile.page == page }
        var covered = 0f
        for (part in parts) {
            val rect =
                RectF(
                    full.left + part.region.left * full.width(),
                    full.top + part.region.top * full.height(),
                    full.left + part.region.right * full.width(),
                    full.top + part.region.bottom * full.height(),
                )
            if (rect.intersect(clip)) covered += rect.width() * rect.height()
        }
        assertEquals(clip.width() * clip.height(), covered, 1f)
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000L
        while (!condition() && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue("Visible decode did not complete", condition())
    }
}
