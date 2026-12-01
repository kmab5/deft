package com.kmab.deft.feature.stats

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.core.designsystem.icons.DeftIcons
import com.kmab.deft.core.model.TrackingPreferences
import com.kmab.deft.tracking.GoalProgress
import com.kmab.deft.tracking.PersonalRecords
import com.kmab.deft.tracking.StatsHistory
import com.kmab.deft.tracking.StatsSummary
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.absoluteValue
import kotlin.math.roundToInt

internal data class DashboardRequest(
    val history: StatsHistory,
    val preferences: TrackingPreferences,
    val today: LocalDate,
    val start: LocalDate?,
    val end: LocalDate,
) {
    fun calculate() =
        Dashboard(
            this,
            history.summary(start, end, preferences.streakMinutes),
            history.goals(today, preferences.annualBookGoal, preferences.dailyMinutesGoal),
        )
}

internal data class Dashboard(
    val request: DashboardRequest,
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

    val finishes = remember(summary, first, end) { finishBars(summary.finishesByDate, first, end) }
    PanelPair({ Overview(summary) }, { ReadingCalendar(first, end, summary.secondsByDate) })
    PanelPair({ PatternCharts(summary, finishes) }, { BookCharts(summary) })
    PersonalBests(summary.records)
}

@Composable
private fun Overview(summary: StatsSummary) {
    StatsPanel {
        SectionTitle("Reading overview", DeftIcons.Books)
        Text("time read", style = DeftTypography.label, color = LocalDeftColors.current.muted)
        Text(
            duration(summary.activeSeconds),
            style = DeftTypography.display,
            color = LocalDeftColors.current.accentText,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MiniMetric("finished", summary.finished.toString(), Modifier.weight(1f))
            MiniMetric("pages read", summary.pages.toString(), Modifier.weight(1f))
            MiniMetric("current streak", days(summary.currentStreak), Modifier.weight(1f))
        }
        HorizontalDivider(color = LocalDeftColors.current.line)
        ValueRow("Longest streak", days(summary.longestStreak))
        ValueRow("Average speed", speed(summary.pagesPerHour))
        ValueRow("Abandoned rate", summary.abandonedRate?.let { "${(it * PERCENT).roundToInt()}%" } ?: "—")
    }
}

@Composable
private fun PatternCharts(
    summary: StatsSummary,
    finishes: List<ChartBar>,
) {
    ChartPanel("Reading patterns", listOf("Time of day", "Day of week", "Books finished")) { mode ->
        when (mode) {
            "Time of day" ->
                (0 until HOURS_PER_DAY).map {
                    val amount = summary.secondsByHour[it] ?: 0
                    ChartBar(hourLabel(it), amount, duration(amount))
                }
            "Day of week" ->
                DayOfWeek.values().map {
                    val amount = summary.secondsByWeekday[it] ?: 0
                    ChartBar(it.getDisplayName(TextStyle.FULL, Locale.getDefault()), amount, duration(amount))
                }
            else -> finishes
        }
    }
}

@Composable
private fun BookCharts(summary: StatsSummary) {
    ChartPanel("Book breakdown", listOf("Formats", "Book length", "Ratings")) { mode ->
        when (mode) {
            "Formats" -> summary.formats.map { booksBar(it.key, it.value) }
            "Book length" -> summary.lengths.map { booksBar(it.key, it.value) }
            else -> summary.ratings.toSortedMap().map { booksBar("${it.key} ★", it.value) }
        }
    }
}

@Composable
private fun MiniMetric(
    label: String,
    value: String,
    modifier: Modifier,
) {
    Column(modifier) {
        Text(value, style = DeftTypography.statMedium)
        Text(label, style = DeftTypography.label, color = LocalDeftColors.current.muted)
    }
}

@Composable
private fun ChartPanel(
    title: String,
    choices: List<String>,
    data: (String) -> List<ChartBar>,
) {
    var selected by rememberSaveable { mutableStateOf(choices.first()) }
    var menu by remember { mutableStateOf(false) }
    StatsPanel {
        SectionTitle(title, DeftIcons.Stats)
        Box {
            OutlinedButton(onClick = { menu = true }) {
                Text(selected)
                Icon(DeftActionIcons.ChevronRight, null, Modifier.size(18.dp).rotate(DROPDOWN_ROTATION))
            }
            DropdownMenu(
                expanded = menu,
                onDismissRequest = { menu = false },
                containerColor = LocalDeftColors.current.surface,
            ) {
                choices.forEach { choice ->
                    DropdownMenuItem(text = { Text(choice) }, onClick = {
                        selected = choice
                        menu = false
                    }, trailingIcon = { if (choice == selected) Icon(DeftActionIcons.Check, "selected") })
                }
            }
        }
        Crossfade(selected, label = "chart measure") { choice -> BarChart(choice, data(choice)) }
    }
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
            counts.toSortedMap().map { (year, count) -> booksBar(year.toString(), count) }
        }
        ChronoUnit.DAYS.between(start, end) > DAYS_BEFORE_MONTHLY -> {
            val counts =
                finishes.entries.groupBy { YearMonth.from(it.key) }.mapValues { (_, entries) ->
                    entries.sumOf { it.value }
                }
            counts.toSortedMap().map { (month, count) ->
                booksBar(month.format(DateTimeFormatter.ofPattern("MMM yyyy")), count)
            }
        }
        else ->
            finishes.toSortedMap().map { (date, count) ->
                booksBar(date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)), count)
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
    StatsPanel {
        SectionTitle("Personal bests", DeftActionIcons.Trophy)
        rows.forEach { (label, value) -> ValueRow(label, value) }
    }
}

@Composable
internal fun GoalSection(
    preferences: TrackingPreferences,
    progress: GoalProgress,
    onOpenGoals: () -> Unit,
) {
    StatsPanel {
        SectionTitle("Goals", DeftActionIcons.Finished)
        preferences.annualBookGoal?.let { target ->
            GoalMeter("${progress.yearFinished} / $target books this year", progress.yearFinished.toFloat() / target)
            val difference = progress.paceDifference
            val pace =
                when {
                    difference > 0 -> "$difference ahead of schedule"
                    difference < 0 -> "${difference.absoluteValue} behind schedule"
                    else -> "on schedule"
                }
            Text(pace, style = DeftTypography.label, color = LocalDeftColors.current.muted)
        }
        preferences.dailyMinutesGoal?.let { target ->
            val minutes = progress.todaySeconds / SECONDS_PER_MINUTE
            GoalMeter(
                "$minutes / $target minutes today",
                progress.todaySeconds.toFloat() / (target * SECONDS_PER_MINUTE),
            )
        }
        StatsLink("edit goals", DeftActionIcons.Settings, onOpenGoals)
    }
}

@Composable
private fun GoalMeter(
    label: String,
    fraction: Float,
) {
    Text(label, style = DeftTypography.mono)
    val progress by animateFloatAsState(fraction.coerceIn(0f, 1f), label = "goal progress")
    LinearProgressIndicator(
        progress = { progress },
        modifier = Modifier.fillMaxWidth(),
        color = LocalDeftColors.current.accent,
        trackColor = LocalDeftColors.current.surface2,
    )
}

internal fun hourLabel(hour: Int) = "%02d:00".format(Locale.getDefault(), hour)

private fun booksBar(
    label: String,
    value: Int,
): ChartBar {
    val amount = if (value == 1) "1 book" else "$value books"
    return ChartBar(label, value.toLong(), amount)
}

private fun days(count: Int) = if (count == 1) "1 day" else "$count days"

private fun speed(value: Double?) = value?.let { "${it.roundToInt()} pages/h" } ?: "—"

private const val DAYS_BEFORE_MONTHLY = 45
private const val MONTHS_BEFORE_YEARLY = 24
private const val HOURS_PER_DAY = 24
private const val PERCENT = 100
