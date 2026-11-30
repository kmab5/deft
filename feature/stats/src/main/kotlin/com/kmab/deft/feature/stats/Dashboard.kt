package com.kmab.deft.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.StatTile
import com.kmab.deft.core.model.TrackingPreferences
import com.kmab.deft.tracking.GoalProgress
import com.kmab.deft.tracking.PersonalRecords
import com.kmab.deft.tracking.StatsSummary
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

internal data class Dashboard(
    val summary: StatsSummary,
    val goals: GoalProgress,
) {
    val empty get() = summary.activeSeconds == 0L && summary.finished == 0 && summary.abandonedRate == null
}

@Composable
internal fun DashboardCharts(
    summary: StatsSummary,
    start: LocalDate?,
    end: LocalDate,
) {
    val first =
        start
            ?: listOfNotNull(summary.secondsByDate.keys.minOrNull(), summary.finishesByDate.keys.minOrNull(), end).min()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("time read", duration(summary.activeSeconds), Modifier.weight(1f))
            StatTile("books finished", summary.finished.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("current streak", days(summary.currentStreak), Modifier.weight(1f))
            StatTile("pages", summary.pages.toString(), Modifier.weight(1f))
        }
        Text("longest streak · ${days(summary.longestStreak)}", style = DeftTypography.mono)
        Text("average speed · ${speed(summary.pagesPerHour)}", style = DeftTypography.mono)
        val rate = summary.abandonedRate?.let { "${(it * PERCENT).roundToInt()}%" } ?: "—"
        Text("abandoned rate · $rate", style = DeftTypography.mono)
    }
    ReadingCalendar(first, end, summary.secondsByDate)
    val finishes = remember(summary, first, end) { finishBars(summary.finishesByDate, first, end) }
    BarChart("books finished", finishes)
    BarChart(
        "time of day",
        (0 until HOURS_PER_DAY).map {
            val amount = summary.secondsByHour[it] ?: 0
            ChartBar(hourLabel(it), amount, duration(amount))
        },
    )
    BarChart(
        "day of week",
        DayOfWeek.values().map {
            val amount = summary.secondsByWeekday[it] ?: 0
            ChartBar(it.getDisplayName(TextStyle.SHORT, Locale.getDefault()), amount, duration(amount))
        },
    )
    BarChart("formats", summary.formats.map { booksBar(it.key, it.value) })
    BarChart("book length", summary.lengths.map { booksBar(it.key, it.value) })
    BarChart("ratings", summary.ratings.toSortedMap().map { booksBar("${it.key} ★", it.value) })
    PersonalBests(summary.records)
}

private fun finishBars(
    finishes: Map<LocalDate, Int>,
    start: LocalDate,
    end: LocalDate,
): List<ChartBar> {
    val months = ChronoUnit.MONTHS.between(YearMonth.from(start), YearMonth.from(end))
    return when {
        months > MONTHS_BEFORE_YEARLY -> {
            val counts =
                finishes.entries.groupBy { it.key.year }.mapValues { (_, entries) ->
                    entries.sumOf { it.value }
                }
            (start.year..end.year).map { booksBar(it.toString(), counts[it] ?: 0) }
        }
        ChronoUnit.DAYS.between(start, end) > DAYS_BEFORE_MONTHLY -> {
            val counts =
                finishes.entries.groupBy { YearMonth.from(it.key) }.mapValues { (_, entries) ->
                    entries.sumOf { it.value }
                }
            (0L..months).map {
                val month = YearMonth.from(start).plusMonths(it)
                booksBar(month.toString(), counts[month] ?: 0)
            }
        }
        else ->
            (start.toEpochDay()..end.toEpochDay()).map {
                val date = LocalDate.ofEpochDay(it)
                booksBar(date.toString(), finishes[date] ?: 0)
            }
    }
}

@Composable
private fun PersonalBests(records: PersonalRecords) {
    val rows =
        listOf(
            "longest session" to duration(records.longestSessionSeconds),
            "busiest day" to duration(records.busiestDaySeconds),
            "longest book finished" to "${records.longestBookPages} pages",
            "fastest finish" to speed(records.fastestPagesPerHour),
            "longest streak" to days(records.longestStreak),
            "books in one month" to records.mostBooksInMonth.toString(),
        )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("personal bests in this range", style = DeftTypography.title)
        rows.forEach { (label, value) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(5.dp).background(LocalDeftColors.current.accent))
                Text(label, Modifier.weight(1f), style = DeftTypography.body)
                Text(value, style = DeftTypography.mono)
            }
        }
    }
}

@Composable
internal fun GoalSection(
    preferences: TrackingPreferences,
    progress: GoalProgress,
    onOpenGoals: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("goals", style = DeftTypography.title)
        preferences.annualBookGoal?.let { target ->
            GoalMeter("${progress.yearFinished} / $target books this year", progress.yearFinished.toFloat() / target)
            val difference = progress.paceDifference
            val pace =
                when {
                    difference > 0 -> "$difference ahead of schedule"
                    difference < 0 -> "${difference.absoluteValue} behind schedule"
                    else -> "on schedule"
                }
            Text(pace, style = DeftTypography.mono)
        }
        preferences.dailyMinutesGoal?.let { target ->
            val minutes = progress.todaySeconds / SECONDS_PER_MINUTE
            GoalMeter(
                "$minutes / $target minutes today",
                progress.todaySeconds.toFloat() / (target * SECONDS_PER_MINUTE),
            )
        }
        DeftButton("edit goals", onOpenGoals, style = DeftButtonStyle.Secondary)
    }
}

@Composable
private fun GoalMeter(
    label: String,
    fraction: Float,
) {
    Text(label, style = DeftTypography.mono)
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth(),
        color = LocalDeftColors.current.accent,
        trackColor = LocalDeftColors.current.surface2,
    )
}

internal fun hourLabel(hour: Int) = "%02d:00".format(Locale.getDefault(), hour)

private fun booksBar(
    label: String,
    value: Int,
) = ChartBar(
    label,
    value.toLong(),
    if (value ==
        1
    ) {
        "1 book"
    } else {
        "$value books"
    },
)

private fun days(count: Int) = if (count == 1) "1 day" else "$count days"

private fun speed(value: Double?) = value?.let { "${it.roundToInt()} pages/h" } ?: "—"

private const val DAYS_BEFORE_MONTHLY = 45
private const val MONTHS_BEFORE_YEARLY = 24
private const val HOURS_PER_DAY = 24
private const val PERCENT = 100
