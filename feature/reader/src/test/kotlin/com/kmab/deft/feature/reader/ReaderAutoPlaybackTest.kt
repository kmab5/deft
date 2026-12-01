package com.kmab.deft.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderAutoPlaybackTest {
    @Test fun showingChromeSuspendsAndDismissingItRestartsOnlyRequestedPlayback() {
        val events = mutableListOf<String>()
        val playback = ReaderAutoPlayback({ _, token -> events.add("play $token") }, { events.add("pause") })
        playback.request(AutoScrollPace(10.0))
        playback.visible(true)
        playback.visible(false)
        playback.visible(false)
        playback.ended(1)
        playback.visible(true)
        playback.stop()
        playback.visible(false)
        playback.visible(true)
        assertEquals(listOf("play 1", "pause", "play 2", "pause"), events)
        assertFalse(playback.requested)
    }

    @Test fun completionClearsPlaybackAndAStaleCallbackCannotCancelTheNextRun() {
        val playback = ReaderAutoPlayback({ _, _ -> }, {})
        playback.visible(true)
        playback.request(AutoScrollPace(5.0))
        playback.visible(false)
        playback.visible(true)
        playback.ended(1)
        assertTrue(playback.requested)
        playback.ended(2)
        assertFalse(playback.requested)
    }

    @Test fun cancelledTouchResumesOnlyIfReaderIsStillUnobscured() {
        var starts = 0
        val playback = ReaderAutoPlayback({ _, _ -> starts++ }, {})
        playback.visible(true)
        playback.request(AutoScrollPace(5.0))
        playback.touch(true)
        playback.touch(false)
        assertEquals(2, starts)
        playback.touch(true)
        playback.visible(false)
        playback.touch(false)
        assertEquals(2, starts)
        playback.visible(true)
        assertEquals(3, starts)
    }

    @Test fun measuredPageTimeChangesWithChapterPagination() {
        val pace = AutoScrollPace(10.0, measured = true)
        assertEquals(20_000L, pace.pageMillis(20, 10))
        assertEquals(5_000L, pace.pageMillis(10, 20))
        assertEquals(10_000L, AutoScrollPace(10.0).pageMillis(20, 10))
    }
}
