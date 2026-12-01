package com.kmab.deft.feature.stats

import java.time.LocalDate

internal data class YearBucket(
    val start: LocalDate,
    val end: LocalDate,
    val seconds: Long,
    val finishes: Int,
)

internal fun yearBuckets(
    year: Int,
    seconds: Map<LocalDate, Long>,
    finishes: Map<LocalDate, Int>,
): List<YearBucket> {
    val first = LocalDate.of(year, 1, 1)
    val length = first.lengthOfYear()
    return List(BUCKET_COUNT) { index ->
        val start = index * length / BUCKET_COUNT
        val next = (index + 1) * length / BUCKET_COUNT
        var totalSeconds = 0L
        var totalFinishes = 0
        for (offset in start until next) {
            val date = first.plusDays(offset.toLong())
            totalSeconds += seconds[date] ?: 0L
            totalFinishes += finishes[date] ?: 0
        }
        YearBucket(first.plusDays(start.toLong()), first.plusDays(next - 1L), totalSeconds, totalFinishes)
    }
}

internal const val GRID_SIDE = 10
private const val BUCKET_COUNT = GRID_SIDE * GRID_SIDE
