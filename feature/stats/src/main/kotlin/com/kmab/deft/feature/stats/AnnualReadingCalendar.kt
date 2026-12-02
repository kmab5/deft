package com.kmab.deft.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.tracking.ReadingDay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

@Composable
internal fun AnnualReadingCalendar(
    end: LocalDate,
    days: Map<LocalDate, ReadingDay>,
    openDay: (LocalDate) -> Unit,
) {
    val first = end.withDayOfYear(1)
    val last = first.plusYears(1).minusDays(1)
    val monday = first.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val weekCount = ChronoUnit.WEEKS.between(monday, last).toInt() + 1
    val latest = remember(end, days) { days.keys.filter { it in first..end }.maxOrNull() ?: end }
    var selectedEpoch by rememberSaveable(end.year) { mutableLongStateOf(latest.toEpochDay()) }
    val selectedDate = LocalDate.ofEpochDay(selectedEpoch)
    val scroll = rememberLazyListState(ChronoUnit.WEEKS.between(monday, selectedDate).toInt())
    val peak = remember(days) { days.values.maxOfOrNull { it.seconds }?.coerceAtLeast(1L) ?: 1L }
    val cell = 18.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AnnualWeekdays(cell)
        LazyRow(state = scroll, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            items(weekCount) { week ->
                val start = monday.plusWeeks(week.toLong())
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    WeekMonthHeader(start, first, last, cell)
                    DayOfWeek.values().forEach { weekday ->
                        val day = start.plusDays(weekday.ordinal.toLong())
                        if (day in first..last) {
                            val details = days[day] ?: ReadingDay()
                            AnnualDay(
                                day = day,
                                details = details,
                                peak = peak,
                                selected = selectedDate == day,
                                cell = cell,
                                choose = { selectedEpoch = day.toEpochDay() },
                                open = {
                                    selectedEpoch = day.toEpochDay()
                                    openDay(day)
                                },
                            )
                        } else {
                            Spacer(Modifier.size(cell))
                        }
                    }
                }
            }
        }
    }
    CalendarInfo(selectedDate, days[selectedDate] ?: ReadingDay()) { openDay(selectedDate) }
}

@Composable
private fun AnnualWeekdays(cell: Dp) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Spacer(Modifier.height(cell))
        DayOfWeek.values().forEach { weekday ->
            Box(Modifier.height(cell), contentAlignment = Alignment.CenterStart) {
                Text(
                    weekday.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    style = DeftTypography.monoSmall,
                    color = LocalDeftColors.current.muted,
                )
            }
        }
    }
}

@Composable
private fun WeekMonthHeader(
    start: LocalDate,
    first: LocalDate,
    last: LocalDate,
    cell: Dp,
) {
    val firstInWeek = maxOf(start, first)
    val lastInWeek = minOf(start.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)), last)
    val monthStart = lastInWeek.withDayOfMonth(1)
    Box(Modifier.width(cell).height(cell), contentAlignment = Alignment.BottomStart) {
        if (monthStart >= firstInWeek) {
            Text(
                monthStart.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                Modifier.wrapContentWidth(Alignment.Start, unbounded = true),
                style = DeftTypography.monoSmall,
                color = LocalDeftColors.current.muted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun AnnualDay(
    day: LocalDate,
    details: ReadingDay,
    peak: Long,
    selected: Boolean,
    cell: Dp,
    choose: () -> Unit,
    open: () -> Unit,
) {
    val shade = heatColor(details.seconds.toFloat() / peak)
    val shape = RoundedCornerShape(4.dp)
    val label =
        buildString {
            append("$day, ${duration(details.seconds)}")
            if (details.finishes > 0) append(", ${details.finishes} finished")
        }
    val outline = LocalDeftColors.current.finishedText
    val border = if (details.finishes > 0) Modifier.border(2.dp, outline, shape) else Modifier
    Box(
        Modifier
            .size(cell)
            .clip(shape)
            .background(shade)
            .then(border)
            .combinedClickable(onClick = choose, onDoubleClick = open, role = Role.Button)
            .semantics {
                contentDescription = label
                this.selected = selected
            },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            val mark = if (shade.luminance() > CONTRAST_THRESHOLD) Color.Black else Color.White
            Box(Modifier.size(6.dp).background(mark, CircleShape))
        }
    }
}

private const val CONTRAST_THRESHOLD = 0.179f
