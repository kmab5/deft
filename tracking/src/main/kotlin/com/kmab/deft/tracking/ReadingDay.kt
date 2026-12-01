package com.kmab.deft.tracking

import com.kmab.deft.core.model.ReadThrough
import com.kmab.deft.core.model.ReadThroughOutcome
import java.time.LocalDate

data class DailyBook(
    val title: String,
    val seconds: Long,
    val pages: Int,
    val finishes: Int,
)

data class ReadingDay(
    val books: List<DailyBook> = emptyList(),
    val sessions: Int = 0,
    val hours: Map<Int, Long> = emptyMap(),
) {
    val seconds get() = books.sumOf { it.seconds }
    val pages get() = books.sumOf { it.pages }
    val finishes get() = books.sumOf { it.finishes }
}

internal fun readingCalendar(
    range: ClosedRange<LocalDate>,
    times: List<HourSlice>,
    pace: List<HourSlice>,
    outcomes: List<Pair<ReadThrough, LocalDate>>,
    books: Map<Long, StatsBook>,
): Map<LocalDate, ReadingDay> {
    val active = times.filter { it.date in range }.groupBy { it.date }
    val progress = pace.filter { it.pages > 0 && it.date in range }.groupBy { it.date }
    val finished =
        outcomes
            .filter { it.first.outcome == ReadThroughOutcome.FINISHED && it.second in range }
            .groupBy({ it.second }, { it.first.bookId })
    return (active.keys + progress.keys + finished.keys).associateWith { day ->
        val intervals = active[day].orEmpty()
        val seconds = intervals.sumByKey({ it.session.bookId }, { it.seconds })
        val pages = progress[day].orEmpty().groupingBy { it.session.bookId }.fold(0) { sum, slice -> sum + slice.pages }
        val finishes = finished[day].orEmpty().groupingBy { it }.eachCount()
        ReadingDay(
            (seconds.keys + pages.keys + finishes.keys)
                .map { id ->
                    DailyBook(books.getValue(id).title, seconds[id] ?: 0L, pages[id] ?: 0, finishes[id] ?: 0)
                }.sortedWith(compareByDescending<DailyBook> { it.seconds }.thenBy { it.title }),
            intervals.distinctBy { it.session.id }.size,
            intervals.sumByKey({ it.hour }, { it.seconds }),
        )
    }
}
