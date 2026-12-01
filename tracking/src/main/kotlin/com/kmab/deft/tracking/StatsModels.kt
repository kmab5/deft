package com.kmab.deft.tracking

import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.BookState
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month

data class StatsBook(
    val id: Long,
    val title: String,
    val authors: List<String>,
    val format: BookFormat,
    val pageCount: Int?,
    val progression: Double,
    val rating: Double?,
    val coverPath: String?,
)

data class BookStats(
    val activeSeconds: Long,
    val sessionCount: Int,
    val averageSessionSeconds: Long,
    val pagesPerHour: Double?,
    val estimatedSecondsLeft: Long?,
    val readCount: Int,
)

data class GroupStats(
    val finished: Int,
    val total: Int,
    val activeSeconds: Long,
    val averageRating: Double?,
    val states: Map<BookState, Int>,
)

data class PersonalRecords(
    val longestSessionSeconds: Long,
    val busiestDaySeconds: Long,
    val longestBookPages: Int,
    val fastestPagesPerHour: Double?,
    val longestStreak: Int,
    val mostBooksInMonth: Int,
)

data class StatsSummary(
    val activeSeconds: Long,
    val finished: Int,
    val pages: Int,
    val currentStreak: Int,
    val longestStreak: Int,
    val pagesPerHour: Double?,
    val abandonedRate: Double?,
    val secondsByDate: Map<LocalDate, Long>,
    val finishesByDate: Map<LocalDate, Int>,
    val secondsByHour: Map<Int, Long>,
    val secondsByWeekday: Map<DayOfWeek, Long>,
    val formats: Map<String, Int>,
    val lengths: Map<String, Int>,
    val ratings: Map<Double, Int>,
    val records: PersonalRecords,
)

data class GoalProgress(
    val yearFinished: Int,
    val paceDifference: Int,
    val todaySeconds: Long,
    val dailyGoalMet: Boolean,
)

data class YearReview(
    val summary: StatsSummary,
    val topRatedBooks: List<StatsBook>,
    val longestBook: String?,
    val mostReadAuthor: String?,
    val busiestMonth: Month?,
    val favoriteHour: Int?,
) {
    val topRated: List<String> get() = topRatedBooks.map { it.title }
}
