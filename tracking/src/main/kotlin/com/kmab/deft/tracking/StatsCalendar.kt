package com.kmab.deft.tracking

import com.kmab.deft.core.model.ReadingSession
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal const val SECONDS_PER_HOUR = 3600
internal const val SECONDS_PER_MINUTE = 60

// A navigation or an automated locator update alone is not a manual reading sample.
internal val ReadingSession.isMeasured: Boolean get() = pagesTurned > 0 && startPosition != null && endPosition != null

internal val ReadingSession.manualPages: Int get() {
    if (pagesTurned == 0) return 0
    manualPositionDelta?.let { return it.coerceAtLeast(0) }
    // Older sessions recorded only endpoints. A seek can span a whole book in one turn.
    val first = startPosition ?: return 0
    val last = endPosition ?: return 0
    return (last - first).coerceIn(0, pagesTurned)
}

internal fun measuredRate(
    pages: Int,
    seconds: Long,
): Double? = if (pages > 0 && seconds > 0) pages.toDouble() * SECONDS_PER_HOUR / seconds else null

internal fun List<ReadingSession>.rate(): Double? {
    val measured = filter { it.isMeasured }
    return measuredRate(measured.sumOf { it.manualPages }, measured.sumOf { it.activeSeconds })
}

internal data class HourSlice(
    val session: ReadingSession,
    val date: LocalDate,
    val hour: Int,
    val seconds: Long,
    val pages: Int,
)

/** Only cumulative counters survive checkpoints. Allocate them by elapsed wall time at the
 * recording's own offset, rounding cumulative endpoints so every second and page is conserved. */
internal fun ReadingSession.hourSlices(): List<HourSlice> {
    val offset = ZoneOffset.ofTotalSeconds(zoneOffsetSeconds)
    var cursor = startedAt.atOffset(offset)
    val elapsed = Duration.between(startedAt, endedAt).toMillis()
    if (elapsed <= 0) return listOf(HourSlice(this, cursor.toLocalDate(), cursor.hour, activeSeconds, manualPages))
    val end = endedAt.atOffset(offset)
    var assignedSeconds = 0L
    var assignedPages = 0
    return buildList {
        while (cursor < end) {
            val next =
                minOf(
                    end,
                    cursor
                        .withMinute(0)
                        .withSecond(0)
                        .withNano(0)
                        .plusHours(1),
                )
            val fraction = Duration.between(startedAt, next).toMillis().toDouble() / elapsed
            val cumulativeSeconds = (activeSeconds * fraction).roundToLong()
            val cumulativePages = (manualPages * fraction).roundToInt()
            add(
                HourSlice(
                    this@hourSlices,
                    cursor.toLocalDate(),
                    cursor.hour,
                    cumulativeSeconds - assignedSeconds,
                    cumulativePages - assignedPages,
                ),
            )
            assignedSeconds = cumulativeSeconds
            assignedPages = cumulativePages
            cursor = next
        }
    }
}

data class ReadingStreak(
    val days: Int,
    val extendedToday: Boolean,
)

internal fun Map<LocalDate, Long>.streakAt(
    end: LocalDate,
    minutes: Int,
): ReadingStreak =
    ReadingStreak(
        streaks(filterKeys { it <= end }, end, minutes).first,
        (this[end] ?: 0L) >= minutes * SECONDS_PER_MINUTE.toLong(),
    )

internal fun streaks(
    days: Map<LocalDate, Long>,
    end: LocalDate,
    minutes: Int,
): Pair<Int, Int> {
    val qualifying = days.filterValues { it > 0 && it >= minutes.toLong() * SECONDS_PER_MINUTE }.keys.sorted()
    var previous: LocalDate? = null
    var run = 0
    var longest = 0
    for (date in qualifying) {
        run = if (previous?.plusDays(1) == date) run + 1 else 1
        longest = maxOf(longest, run)
        previous = date
    }
    val current = if (previous != null && previous >= end.minusDays(1)) run else 0
    return current to longest
}

internal fun <T, K> Iterable<T>.sumByKey(
    key: (T) -> K,
    value: (T) -> Long,
): Map<K, Long> = groupingBy(key).fold(0L) { total, item -> total + value(item) }
