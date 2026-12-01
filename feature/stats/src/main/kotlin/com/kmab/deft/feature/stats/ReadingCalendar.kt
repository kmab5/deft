package com.kmab.deft.feature.stats

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftSwitch
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.tracking.ReadingDay
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun ReadingCalendar(
    start: LocalDate,
    end: LocalDate,
    days: Map<LocalDate, ReadingDay>,
    yearly: Boolean = false,
    openDay: (LocalDate) -> Unit,
) {
    var compact by rememberSaveable { mutableStateOf(false) }
    StatsPanel {
        SectionTitle("Reading calendar", DeftActionIcons.Calendar)
        if (yearly) {
            Row(
                Modifier.fillMaxWidth().toggleable(compact, role = Role.Switch) { compact = it },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Compact mode", Modifier.weight(1f), style = DeftTypography.label)
                DeftSwitch(compact, onCheckedChange = null)
            }
        }
        if (yearly && compact) {
            val seconds = remember(days) { days.mapValues { it.value.seconds } }
            val finishes = remember(days) { days.mapValues { it.value.finishes } }
            Text(
                "${end.year} · Each square represents 1% of the year",
                style = DeftTypography.label,
                color = LocalDeftColors.current.muted,
            )
            CompactYearHeatmap(end.year, seconds, finishes, Modifier.size(160.dp).align(Alignment.CenterHorizontally))
            HeatLegend(finishes.values.any { it > 0 })
        } else {
            CalendarMonth(start, end, days, openDay)
        }
    }
}

@Composable
private fun CalendarMonth(
    start: LocalDate,
    end: LocalDate,
    days: Map<LocalDate, ReadingDay>,
    openDay: (LocalDate) -> Unit,
) {
    val c = LocalDeftColors.current
    var focus by rememberSaveable(start, end) { mutableLongStateOf((days.keys.maxOrNull() ?: end).toEpochDay()) }
    val selected = LocalDate.ofEpochDay(focus)
    val month = YearMonth.from(selected)
    val first = month.atDay(1)
    val last = month.atEndOfMonth()
    val max = days.values.maxOfOrNull { it.seconds }?.coerceAtLeast(1L) ?: 1L
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        var jump by rememberSaveable { mutableStateOf(false) }
        if (jump) {
            StatsDatePicker(selected, start, end, onDismiss = { jump = false }) {
                focus = it.toEpochDay()
                jump = false
            }
        }
        Box(Modifier.weight(1f)) {
            TextButton(onClick = { jump = true }) {
                Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), style = DeftTypography.title)
            }
        }
        MonthArrow(false, start < first) { focus = first.minusDays(1).toEpochDay() }
        MonthArrow(true, end > last) { focus = last.plusDays(1).toEpochDay() }
    }
    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DayOfWeek.values().forEach {
                Text(
                    it.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = DeftTypography.monoSmall,
                    color = c.muted,
                )
            }
        }
        val offset = first.dayOfWeek.value - 1
        val firstVisible = maxOf(first, start)
        val lastVisible = minOf(last, end)
        val firstWeek = (offset + firstVisible.dayOfMonth - 1) / DAYS_IN_WEEK
        val lastWeek = (offset + lastVisible.dayOfMonth - 1) / DAYS_IN_WEEK
        for (week in firstWeek..lastWeek) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(DAYS_IN_WEEK) { weekday ->
                    val day = first.plusDays((week * DAYS_IN_WEEK + weekday - offset).toLong())
                    if (day in firstVisible..lastVisible) {
                        val details = days[day] ?: ReadingDay()
                        CalendarDay(
                            day,
                            details,
                            details.seconds.toFloat() / max,
                            day == selected,
                            Modifier.weight(1f),
                            choose = { focus = day.toEpochDay() },
                            open = {
                                focus = day.toEpochDay()
                                openDay(day)
                            },
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
    CalendarInfo(selected, days[selected] ?: ReadingDay()) { openDay(selected) }
    HeatLegend(days.values.any { it.finishes > 0 })
}

@Composable
private fun HeatLegend(showFinishes: Boolean) {
    val c = LocalDeftColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Less", style = DeftTypography.monoSmall, color = c.muted)
        repeat(HEAT_STEPS + 1) { level ->
            Box(Modifier.size(12.dp).background(heatColor(level.toFloat() / HEAT_STEPS), RoundedCornerShape(3.dp)))
        }
        Text("More", style = DeftTypography.monoSmall, color = c.muted)
        if (showFinishes) {
            Spacer(Modifier.size(4.dp))
            Box(Modifier.size(14.dp).border(2.dp, c.finishedText, RoundedCornerShape(3.dp)))
            Text("Book finished", style = DeftTypography.monoSmall, color = c.muted)
        }
    }
}

@Composable
private fun MonthArrow(
    next: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(
            DeftActionIcons.ChevronRight,
            if (next) "next month" else "previous month",
            Modifier.rotate(if (next) 0f else BACKWARD_ROTATION),
        )
    }
}

@Composable
internal fun heatColor(intensity: Float): Color {
    val c = LocalDeftColors.current
    val level =
        kotlin.math
            .ceil(intensity * HEAT_STEPS)
            .toInt()
            .coerceIn(0, HEAT_STEPS)
    return lerp(c.surface2, c.accent, level.toFloat() / HEAT_STEPS)
}

@Composable
private fun CalendarDay(
    day: LocalDate,
    details: ReadingDay,
    intensity: Float,
    selected: Boolean,
    modifier: Modifier,
    choose: () -> Unit,
    open: () -> Unit,
) {
    val c = LocalDeftColors.current
    val shade by animateColorAsState(heatColor(intensity), label = "reading intensity")
    val shape = RoundedCornerShape(6.dp)
    val ink = if (shade.luminance() > CONTRAST_THRESHOLD) Color.Black else Color.White
    val completed = details.finishes > 0
    val label =
        buildString {
            append("$day, ${duration(details.seconds)}")
            if (completed) append(", ${details.finishes} finished")
        }
    Column(
        modifier
            .clip(shape)
            .background(shade)
            .then(if (completed) Modifier.border(BorderStroke(2.dp, c.finishedText), shape) else Modifier)
            .combinedClickable(onClick = choose, onDoubleClick = open, role = Role.Button)
            .semantics {
                contentDescription = label
                this.selected = selected
            }.heightIn(min = 44.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val numberColor = if (selected) shade else ink
        Text(
            day.dayOfMonth.toString(),
            modifier =
                Modifier
                    .background(if (selected) ink else Color.Transparent, CircleShape)
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            style = DeftTypography.label,
            color = if (selected || details.seconds > 0) numberColor else c.muted,
        )
    }
}

private const val DAYS_IN_WEEK = 7
private const val HEAT_STEPS = 4
private const val CONTRAST_THRESHOLD = 0.179f
