package com.kmab.deft.feature.stats

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kmab.deft.core.designsystem.DeftShapes
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.core.model.TrackingPreferences
import com.kmab.deft.core.model.YearReviewStyle
import com.kmab.deft.tracking.StatsHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.TemporalAdjusters

@Composable
fun StatsScreen(onOpenGoals: () -> Unit) {
    val model: StatsViewModel = hiltViewModel()
    val history by model.history.collectAsStateWithLifecycle(initialValue = null)
    val preferences by model.preferences.collectAsStateWithLifecycle(initialValue = null)
    val today by produceState(LocalDate.now()) {
        while (true) {
            value = LocalDate.now()
            delay(DATE_REFRESH_MILLIS)
        }
    }
    val current = history
    val settings = preferences
    if (current != null && settings != null) {
        StatsContent(current, settings, today, model::saveReviewStyle, onOpenGoals)
    } else {
        LoadingStats()
    }
}

private enum class Range(
    val label: String,
) {
    TODAY("Today"),
    DAY("Choose a day"),
    WEEK("This week"),
    MONTH("This month"),
    YEAR("This year"),
    ALL("All time"),
    CUSTOM("Custom dates"),
}

@Composable
internal fun StatsContent(
    history: StatsHistory,
    preferences: TrackingPreferences,
    today: LocalDate,
    saveReviewStyle: suspend (YearReviewStyle) -> Unit = {},
    onOpenGoals: () -> Unit,
) {
    var range by rememberSaveable { mutableStateOf(Range.MONTH) }
    var customStart by rememberSaveable { mutableStateOf(today.withDayOfMonth(1).toEpochDay()) }
    var customEnd by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    var pickingDates by rememberSaveable { mutableStateOf(false) }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var selectedDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickingDay by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState()
    if (pickingDay) {
        StatsDatePicker(today, end = today, onDismiss = { pickingDay = false }) {
            selectedDay = it.toEpochDay()
            pickingDay = false
        }
    }
    selectedDay?.let { epoch ->
        DailyStatsSheet(history, LocalDate.ofEpochDay(epoch), today, { selectedDay = it.toEpochDay() }) {
            selectedDay = null
        }
    }
    if (reviewing) {
        BackHandler { reviewing = false }
        YearReviewScreen(history, preferences, today.year, saveReviewStyle) { reviewing = false }
        return
    }
    val start = range.startDate(today, customStart)
    val end = if (range == Range.CUSTOM) LocalDate.ofEpochDay(customEnd) else today
    if (pickingDates) {
        CustomDates(LocalDate.ofEpochDay(customStart), LocalDate.ofEpochDay(customEnd), {
            pickingDates = false
        }) { first, last ->
            customStart = first.toEpochDay()
            customEnd = last.toEpochDay()
            range = Range.CUSTOM
            pickingDates = false
        }
    }
    val request = DashboardRequest(history, preferences, today, start, end)
    val result by produceState<Dashboard?>(initialValue = null, key1 = request) {
        value = withContext(Dispatchers.Default) { request.calculate() }
    }
    val pending = result?.request != request
    var showProgress by remember(request) { mutableStateOf(false) }
    LaunchedEffect(request, pending) {
        if (pending) delay(LOADING_DELAY_MILLIS)
        showProgress = pending
    }
    Column(Modifier.verticalScroll(scroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            DateRangeControl(range, start, end) { option ->
                when (option) {
                    Range.TODAY -> selectedDay = today.toEpochDay()
                    Range.DAY -> pickingDay = true
                    Range.CUSTOM -> pickingDates = true
                    else -> range = option
                }
            }
            Box(Modifier.fillMaxWidth().height(4.dp)) {
                if (showProgress) LoadingStats()
            }
        }
        result?.let { dashboard ->
            DashboardReading(dashboard, range == Range.YEAR && !pending) { selectedDay = it.toEpochDay() }
            val source = dashboard.request
            GoalSection(source.preferences, dashboard.goals, onOpenGoals)
            StatsLink("year in review", DeftActionIcons.Reading) { reviewing = true }
        }
    }
}

@Composable
private fun DashboardReading(
    dashboard: Dashboard,
    yearly: Boolean,
    openDay: (LocalDate) -> Unit,
) {
    val source = dashboard.request
    if (dashboard.empty) {
        EmptyPeriod(source.history.sessions.isEmpty() && source.history.readThroughs.isEmpty())
        if (yearly) ReadingCalendar(source.end.withDayOfYear(1), source.end, dashboard.calendar, true, openDay)
        if (dashboard.hasRecords) PersonalBests(dashboard.summary.records)
    } else {
        DashboardCharts(dashboard, yearly, openDay)
    }
}

@Composable
internal fun LoadingStats() {
    val c = LocalDeftColors.current
    LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Loading reading statistics" },
        color = c.accent,
        trackColor = c.surface2,
    )
}

private const val LOADING_DELAY_MILLIS = 180L

private const val DATE_REFRESH_MILLIS = 60_000L

@Composable
private fun EmptyPeriod(noHistory: Boolean) {
    val guidance =
        if (noHistory) {
            "Open a book. The clock starts itself."
        } else {
            "Choose a different date range to see your reading."
        }
    StatsPanel {
        SectionTitle(if (noHistory) "no sessions yet." else "no reading in this range.", DeftActionIcons.Reading)
        Text(
            guidance,
            style = DeftTypography.body,
            color = LocalDeftColors.current.muted,
        )
    }
}

private fun Range.startDate(
    today: LocalDate,
    customStart: Long,
): LocalDate? =
    when (this) {
        Range.TODAY, Range.DAY -> today
        Range.WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        Range.MONTH -> today.withDayOfMonth(1)
        Range.YEAR -> today.withDayOfYear(1)
        Range.ALL -> null
        Range.CUSTOM -> LocalDate.ofEpochDay(customStart)
    }

@Composable
private fun DateRangeControl(
    range: Range,
    start: LocalDate?,
    end: LocalDate,
    select: (Range) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val c = LocalDeftColors.current
    val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    val dates =
        if (start ==
            null
        ) {
            "Through " + end.format(format)
        } else {
            start.format(format) + " – " + end.format(format)
        }
    Box {
        StatsLinkWithDate(range.label, dates) { open = true }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = DeftShapes.card,
            containerColor = c.surface,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = BorderStroke(1.dp, c.line),
        ) {
            Range.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label, color = c.text, style = DeftTypography.body) },
                    trailingIcon = {
                        if (option == range) Icon(DeftActionIcons.Check, "selected", tint = c.accentText)
                    },
                    onClick = {
                        open = false
                        select(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun StatsLinkWithDate(
    label: String,
    dates: String,
    open: () -> Unit,
) {
    val c = LocalDeftColors.current
    Surface(
        onClick = open,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "change date range" },
        shape =
            androidx.compose.foundation.shape
                .RoundedCornerShape(12.dp),
        color = c.surface2,
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(DeftActionIcons.Calendar, null, tint = c.accentText)
            Column(Modifier.weight(1f)) {
                Text(label, style = DeftTypography.title, color = c.text)
                Text(dates, style = DeftTypography.mono, color = c.muted)
            }
            Icon(
                DeftActionIcons.ChevronRight,
                null,
                Modifier.size(20.dp).rotate(DROPDOWN_ROTATION),
                tint = c.accentText,
            )
        }
    }
}
