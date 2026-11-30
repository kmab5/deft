package com.kmab.deft.tracking

import com.kmab.deft.core.model.BookState
import com.kmab.deft.core.model.BookTrackingSnapshot
import com.kmab.deft.core.model.ReadThrough
import com.kmab.deft.core.model.ReadThroughOutcome
import com.kmab.deft.core.model.ReadingSession
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** A transactionally consistent snapshot. Reading history is grouped in its recorded local time. */
class StatsHistory(
    val books: List<StatsBook>,
    readThroughs: List<ReadThrough>,
    sessions: List<ReadingSession>,
    private val fallbackZone: ZoneId = ZoneOffset.UTC,
) {
    private val byId = books.associateBy { it.id }
    val readThroughs = readThroughs.filter { it.bookId in byId }
    val sessions = sessions.filter { it.bookId in byId && it.finalized && !it.browsing && it.qualifies }
    private val byRead = this.sessions.groupBy { it.readThroughId }
    private val sessionsByBook = this.sessions.groupBy { it.bookId }
    private val readsByBook = this.readThroughs.groupBy { it.bookId }
    private val ends = this.readThroughs.mapNotNull { read -> endDate(read)?.let { read to it } }
    private val slices by lazy { this.sessions.flatMap { it.hourSlices() } }
    val overallPagesPerHour by lazy { this.sessions.rate() }

    fun beforeVisit(
        bookId: Long,
        since: Instant,
        finishedId: Long? = null,
    ): StatsHistory =
        StatsHistory(
            books,
            readThroughs.filterNot { it.bookId == bookId && it.id == finishedId },
            sessions.filterNot { it.bookId == bookId && it.startedAt >= since },
            fallbackZone,
        )

    private fun endDate(read: ReadThrough): LocalDate? {
        val end = read.endedAt ?: return null
        val zone = read.endZoneOffsetSeconds?.let(ZoneOffset::ofTotalSeconds) ?: fallbackZone
        return end.atZone(zone).toLocalDate()
    }

    private fun length(book: StatsBook): Int? {
        book.pageCount?.takeIf { it > 0 }?.let { return it }
        // EPUB positions approximate length. Prefer the furthest observation to reduce rounding error.
        val sample =
            sessionsByBook[book.id]
                .orEmpty()
                .filter { it.endPosition != null && it.endProgression > 0 }
                .maxByOrNull { it.endProgression }
        return sample?.let { (it.endPosition!! / it.endProgression).roundToInt().coerceAtLeast(1) }
    }

    fun book(bookId: Long): BookStats {
        val rows = sessionsByBook[bookId].orEmpty()
        val seconds = rows.sumOf { it.activeSeconds }
        val rate = rows.rate()
        val estimateRate = rate ?: overallPagesPerHour
        val item = byId[bookId]
        val remaining = item?.let { length(it)?.times(1 - it.progression.coerceIn(0.0, 1.0)) }
        val estimate =
            if (estimateRate != null && remaining != null) {
                (remaining / estimateRate * SECONDS_PER_HOUR).roundToLong()
            } else {
                null
            }
        return BookStats(
            seconds,
            rows.size,
            seconds / rows.size.coerceAtLeast(1),
            rate,
            estimate,
            readsByBook[bookId].orEmpty().count { it.outcome == ReadThroughOutcome.FINISHED },
        )
    }

    fun breakdown(bookIds: Set<Long>): GroupStats {
        val members = books.filter { it.id in bookIds }
        val states = members.groupingBy { BookTrackingSnapshot(it.id, readsByBook[it.id].orEmpty()).state }.eachCount()
        val ratings = members.mapNotNull { it.rating }
        return GroupStats(
            states[BookState.FINISHED] ?: 0,
            members.size,
            members.sumOf { book -> sessionsByBook[book.id].orEmpty().sumOf { it.activeSeconds } },
            ratings.takeIf { it.isNotEmpty() }?.average(),
            states,
        )
    }

    fun summary(
        start: LocalDate?,
        end: LocalDate,
        streakMinutes: Int = 1,
    ): StatsSummary {
        fun inRange(date: LocalDate) = (start == null || date >= start) && date <= end
        val activity = slices.filter { inRange(it.date) }
        val closed = ends.filter { inRange(it.second) }
        val finished = closed.filter { it.first.outcome == ReadThroughOutcome.FINISHED }
        val abandoned = closed.count { it.first.outcome == ReadThroughOutcome.ABANDONED }
        val days = activity.sumByKey({ it.date }, { it.seconds })
        val (rangeCurrent, longest) = streaks(days, end, streakMinutes)
        val current =
            if (start == null) {
                rangeCurrent
            } else {
                val allDays = slices.filter { it.date <= end }.sumByKey({ it.date }, { it.seconds })
                streaks(allDays, end, streakMinutes).first
            }
        val bookIds = activity.mapTo(mutableSetOf()) { it.session.bookId }
        closed.mapTo(bookIds) { it.first.bookId }
        val represented = books.filter { it.id in bookIds }
        val pages = activity.sumOf { it.pages }
        val records = records(activity, finished, days, longest)
        return StatsSummary(
            days.values.sum(),
            finished.size,
            pages,
            current,
            longest,
            measuredRate(pages, activity.filter { it.session.isMeasured }.sumOf { it.seconds }),
            (finished.size + abandoned).takeIf { it > 0 }?.let { abandoned.toDouble() / it },
            days,
            finished.groupingBy { it.second }.eachCount(),
            activity.sumByKey({ it.hour }, { it.seconds }),
            activity.sumByKey({ it.date.dayOfWeek }, { it.seconds }),
            represented.groupingBy { it.format.displayName }.eachCount(),
            represented.groupingBy { lengthBand(it) }.eachCount(),
            represented.mapNotNull { it.rating }.groupingBy { it }.eachCount(),
            records,
        )
    }

    private fun records(
        activity: List<HourSlice>,
        finished: List<Pair<ReadThrough, LocalDate>>,
        days: Map<LocalDate, Long>,
        longestStreak: Int,
    ): PersonalRecords {
        val lengths = finished.mapNotNull { (read, _) -> byId[read.bookId]?.let { length(it) }?.let { read to it } }
        val fastest =
            lengths
                .filter { it.second >= MIN_RECORD_PAGES }
                .mapNotNull { (read, _) -> byRead[read.id].orEmpty().rate() }
                .maxOrNull()
        return PersonalRecords(
            activity.sumByKey({ it.session.id }, { it.seconds }).values.maxOrNull() ?: 0L,
            days.values.maxOrNull() ?: 0L,
            lengths.maxOfOrNull { it.second } ?: 0,
            fastest,
            longestStreak,
            finished
                .groupingBy { YearMonth.from(it.second) }
                .eachCount()
                .values
                .maxOrNull() ?: 0,
        )
    }

    private fun lengthBand(book: StatsBook): String {
        val pages = length(book) ?: return "Unknown"
        return when {
            pages < MIN_RECORD_PAGES -> "Under 100 pages"
            pages < MEDIUM_LIMIT -> "100–299 pages"
            pages < LONG_LIMIT -> "300–499 pages"
            else -> "500+ pages"
        }
    }

    fun goals(
        today: LocalDate,
        yearlyBooks: Int?,
        dailyMinutes: Int?,
    ): GoalProgress {
        val yearFinished =
            ends.count { (read, date) ->
                read.outcome == ReadThroughOutcome.FINISHED && date.year == today.year && date <= today
            }
        val todaySeconds = slices.filter { it.date == today }.sumOf { it.seconds }
        val expected = yearlyBooks?.let { (it.toLong() * today.dayOfYear / today.lengthOfYear()).toInt() }
        return GoalProgress(
            yearFinished,
            expected?.let { yearFinished - it } ?: 0,
            todaySeconds,
            dailyMinutes != null && todaySeconds >= dailyMinutes.toLong() * SECONDS_PER_MINUTE,
        )
    }

    fun yearInReview(
        year: Int,
        streakMinutes: Int = 1,
    ): YearReview {
        val start = LocalDate.ofYearDay(year, 1)
        val summary = summary(start, start.plusYears(1).minusDays(1), streakMinutes)
        val finished =
            ends
                .filter { it.second.year == year && it.first.outcome == ReadThroughOutcome.FINISHED }
                .mapNotNull { byId[it.first.bookId] }
                .distinctBy { it.id }
                .sortedBy { it.title }
        val rated = finished.filter { it.rating != null }.sortedByDescending { it.rating }
        val authorSeconds = mutableMapOf<String, Long>()
        slices.filter { it.date.year == year }.forEach { slice ->
            byId[slice.session.bookId]?.authors?.forEach { name ->
                authorSeconds[name] = authorSeconds.getOrDefault(name, 0L) + slice.seconds
            }
        }
        val months = summary.secondsByDate.entries.sumByKey({ it.key.month }, { it.value })
        return YearReview(
            summary,
            rated.take(TOP_RATED_COUNT),
            finished.filter { length(it) != null }.maxByOrNull { length(it) ?: 0 }?.title,
            authorSeconds.toSortedMap().maxByOrNull { it.value }?.key,
            months.toSortedMap().maxByOrNull { it.value }?.key,
            summary.secondsByHour
                .toSortedMap()
                .maxByOrNull { it.value }
                ?.key,
        )
    }

    private companion object {
        const val MIN_RECORD_PAGES = 100
        const val MEDIUM_LIMIT = 300
        const val LONG_LIMIT = 500
        const val TOP_RATED_COUNT = 5
    }
}
