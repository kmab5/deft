package com.kmab.deft.tracking

import com.kmab.deft.core.model.BookState
import com.kmab.deft.core.model.BookTrackingSnapshot
import com.kmab.deft.core.model.ReadThrough
import com.kmab.deft.core.model.ReadThroughOutcome
import com.kmab.deft.core.model.ReadingSession
import com.kmab.deft.core.model.StatGroup
import java.time.Instant
import java.time.LocalDate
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
    private val resets: Map<StatGroup, Long> = emptyMap(),
) {
    private val byId = books.associateBy { it.id }
    val readThroughs = readThroughs.filter { it.bookId in byId }
    val sessions = sessions.filter { it.bookId in byId && it.finalized && !it.browsing && it.qualifies }
    private val sessionsByBook = this.sessions.groupBy { it.bookId }
    private val readsByBook = this.readThroughs.groupBy { it.bookId }
    private val ends = this.readThroughs.mapNotNull { read -> read.localEnd(fallbackZone)?.let { read to it } }
    private val slices by lazy { this.sessions.flatMap { it.hourSlices() } }

    private val timeSlices by lazy { slices.since(resets, StatGroup.TIME) }
    private val paceSlices by lazy { slices.since(resets, StatGroup.PACE) }
    private val streakSlices by lazy { slices.since(resets, StatGroup.STREAKS) }
    private val visibleEnds by lazy {
        ends.filter {
            resets.counts(
                StatGroup.FINISHES,
                requireNotNull(it.first.endedAt),
            )
        }
    }
    private val streakDays by lazy { streakSlices.sumByKey({ it.date }, { it.seconds }) }
    private val recordHistory by lazy {
        val recordReads =
            ends.filter { (read, _) ->
                read.outcome == ReadThroughOutcome.FINISHED &&
                    resets.counts(StatGroup.RECORDS, requireNotNull(read.endedAt))
            }
        RecordHistory(
            slices.since(resets, StatGroup.RECORDS),
            recordReads,
            this.sessions.filter { resets.counts(StatGroup.RECORDS, it.startedAt) }.groupBy { it.readThroughId },
        ) { id -> byId[id]?.let(::length) }
    }
    val overallPagesPerHour by lazy { this.sessions.filter { resets.counts(StatGroup.PACE, it.startedAt) }.rate() }

    fun withResets(newResets: Map<StatGroup, Long>): StatsHistory =
        if (resets == newResets) this else StatsHistory(books, readThroughs, sessions, fallbackZone, newResets)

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
            resets,
        )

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
        val timed = rows.filter { resets.counts(StatGroup.TIME, it.startedAt) }
        val seconds = timed.sumOf { it.activeSeconds }
        val rate = rows.filter { resets.counts(StatGroup.PACE, it.startedAt) }.rate()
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
            timed.size,
            seconds / timed.size.coerceAtLeast(1),
            rate,
            estimate,
            visibleEnds.count { it.first.bookId == bookId && it.first.outcome == ReadThroughOutcome.FINISHED },
        )
    }

    fun breakdown(bookIds: Set<Long>): GroupStats {
        val members = books.filter { it.id in bookIds }
        val states = members.groupingBy { BookTrackingSnapshot(it.id, readsByBook[it.id].orEmpty()).state }.eachCount()
        val ratings = members.mapNotNull { it.rating }
        return GroupStats(
            states[BookState.FINISHED] ?: 0,
            members.size,
            timeSlices.filter { it.session.bookId in bookIds }.sumOf { it.seconds },
            ratings.takeIf { it.isNotEmpty() }?.average(),
            states,
        )
    }

    fun calendar(
        start: LocalDate?,
        end: LocalDate,
    ): Map<LocalDate, ReadingDay> =
        readingCalendar((start ?: LocalDate.MIN)..end, timeSlices, paceSlices, visibleEnds, byId)

    fun summary(
        start: LocalDate?,
        end: LocalDate,
        streakMinutes: Int = 1,
    ): StatsSummary {
        fun inRange(date: LocalDate) = (start == null || date >= start) && date <= end
        val activity = timeSlices.filter { inRange(it.date) }
        val measured = paceSlices.filter { inRange(it.date) }
        val closed = visibleEnds.filter { inRange(it.second) }
        val finished = closed.filter { it.first.outcome == ReadThroughOutcome.FINISHED }
        val abandoned = closed.count { it.first.outcome == ReadThroughOutcome.ABANDONED }
        val days = activity.sumByKey({ it.date }, { it.seconds })
        val longest = streaks(streakDays.filterKeys(::inRange), end, streakMinutes).second
        val current = streakDays.streakAt(end, streakMinutes).days
        val bookIds = activity.mapTo(mutableSetOf()) { it.session.bookId }
        measured.filter { it.pages > 0 }.mapTo(bookIds) { it.session.bookId }
        closed.mapTo(bookIds) { it.first.bookId }
        val represented = books.filter { it.id in bookIds }
        val pages = measured.sumOf { it.pages }
        val records = recordHistory.inRange(start, end, streakMinutes)
        return StatsSummary(
            days.values.sum(),
            finished.size,
            pages,
            current,
            longest,
            measuredRate(pages, measured.filter { it.session.isMeasured }.sumOf { it.seconds }),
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
            visibleEnds.count { (read, date) ->
                read.outcome == ReadThroughOutcome.FINISHED && date.year == today.year && date <= today
            }
        val todaySeconds = timeSlices.filter { it.date == today }.sumOf { it.seconds }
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
            visibleEnds
                .filter { it.second.year == year && it.first.outcome == ReadThroughOutcome.FINISHED }
                .mapNotNull { byId[it.first.bookId] }
                .distinctBy { it.id }
                .sortedBy { it.title }
        val rated = finished.filter { it.rating != null }.sortedByDescending { it.rating }
        val authorSeconds = mutableMapOf<String, Long>()
        timeSlices.filter { it.date.year == year }.forEach { slice ->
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

private fun ReadThrough.localEnd(fallback: ZoneId): LocalDate? =
    endedAt?.atZone(endZoneOffsetSeconds?.let(ZoneOffset::ofTotalSeconds) ?: fallback)?.toLocalDate()

private fun Map<StatGroup, Long>.counts(
    group: StatGroup,
    instant: Instant,
): Boolean = get(group)?.let { instant.toEpochMilli() >= it } ?: true

private fun List<HourSlice>.since(
    resets: Map<StatGroup, Long>,
    group: StatGroup,
): List<HourSlice> = if (group in resets) filter { resets.counts(group, it.session.startedAt) } else this
