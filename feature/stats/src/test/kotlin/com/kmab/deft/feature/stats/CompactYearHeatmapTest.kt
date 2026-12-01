package com.kmab.deft.feature.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CompactYearHeatmapTest {
    @Test fun everyDateOccursOnceInChronologicalOrderIncludingLeapDay() {
        for (year in listOf(2024, 2025)) {
            val first = LocalDate.of(year, 1, 1)
            val dates = (1..first.lengthOfYear()).map { first.withDayOfYear(it) }
            val seconds = dates.associateWith { it.dayOfYear.toLong() }
            val finishes = dates.associateWith { it.dayOfYear }
            val buckets = yearBuckets(year, seconds, finishes)
            assertEquals(100, buckets.size)
            assertEquals(first, buckets.first().start)
            assertEquals(dates.last(), buckets.last().end)
            assertTrue(buckets.zipWithNext().all { (a, b) -> a.end.plusDays(1) == b.start })
            buckets.forEach { bucket ->
                val interval = dates.filter { it in bucket.start..bucket.end }
                assertTrue(interval.size in 3..4)
                assertEquals(interval.sumOf { seconds.getValue(it) }, bucket.seconds)
                assertEquals(interval.sumOf { finishes.getValue(it) }, bucket.finishes)
            }
        }
    }

    @Test fun outsideYearIsIgnoredAndFinishesWithoutTimeStillCount() {
        val last = LocalDate.of(2024, 12, 31)
        val seconds = mapOf(last.plusDays(1) to 10L, LocalDate.of(2023, 12, 31) to 20L)
        val buckets = yearBuckets(last.year, seconds, mapOf(last to 2))
        assertTrue(buckets.all { it.seconds == 0L })
        assertEquals(2, buckets.last().finishes)
        assertEquals(2, buckets.sumOf { it.finishes })
    }
}
