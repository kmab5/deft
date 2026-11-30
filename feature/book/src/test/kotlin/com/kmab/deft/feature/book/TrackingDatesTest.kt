package com.kmab.deft.feature.book

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class TrackingDatesTest {
    @Test fun choosingTodayPreservesCurrentTimeInsteadOfMidnight() {
        val now = Instant.parse("2026-11-20T14:20:30Z")
        val today = now.atZone(ZoneId.systemDefault()).toLocalDate().toString()
        val finish = dateInstant(today, now)
        assertEquals(now, finish)
        assertTrue(finish.isAfter(now.minusSeconds(3600)))
    }

    @Test fun dateEditorKeepsTheRecordedFinishOffsetAfterTravel() {
        val end = Instant.parse("2026-11-29T23:30:00Z")
        val offset = 10800.recordedZone()
        assertEquals("2026-11-30", end.localDate(offset))
        assertEquals(end, dateInstant("2026-11-30", end, offset))
        assertEquals(end.minusSeconds(86400), dateInstant("2026-11-29", end, offset))
    }

    @Test fun historicalEditRetainsLocalTime() {
        val original = Instant.parse("2026-11-20T14:20:30Z")
        val result = dateInstant("2026-11-12", original).atZone(ZoneId.systemDefault())
        assertEquals("2026-11-12", result.toLocalDate().toString())
        assertEquals(original.atZone(ZoneId.systemDefault()).toLocalTime(), result.toLocalTime())
    }
}
