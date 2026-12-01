package com.kmab.deft.tracking

import com.kmab.deft.core.model.ReadThrough
import com.kmab.deft.core.model.ReadingSession
import java.time.LocalDate
import java.time.YearMonth

internal class RecordHistory(
    private val slices: List<HourSlice>,
    private val finished: List<Pair<ReadThrough, LocalDate>>,
    private val sessionsByRead: Map<Long?, List<ReadingSession>>,
    private val bookLength: (Long) -> Int?,
) {
    fun inRange(
        start: LocalDate?,
        end: LocalDate,
        streakMinutes: Int,
    ): PersonalRecords {
        fun includes(date: LocalDate) = (start == null || date >= start) && date <= end
        val activity = slices.filter { includes(it.date) }
        val finishes = finished.filter { includes(it.second) }
        val days = activity.sumByKey({ it.date }, { it.seconds })
        val lengths = finishes.mapNotNull { (read, _) -> bookLength(read.bookId)?.let { read to it } }
        return PersonalRecords(
            activity.sumByKey({ it.session.id }, { it.seconds }).values.maxOrNull() ?: 0L,
            days.values.maxOrNull() ?: 0L,
            lengths.maxOfOrNull { it.second } ?: 0,
            lengths
                .filter { it.second >= FAST_FINISH_MIN_PAGES }
                .mapNotNull { sessionsByRead[it.first.id].orEmpty().rate() }
                .maxOrNull(),
            streaks(days, end, streakMinutes).second,
            finishes
                .groupingBy { YearMonth.from(it.second) }
                .eachCount()
                .values
                .maxOrNull() ?: 0,
        )
    }
}

private const val FAST_FINISH_MIN_PAGES = 100
