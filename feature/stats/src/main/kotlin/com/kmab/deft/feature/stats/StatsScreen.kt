package com.kmab.deft.feature.stats

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.FilterChip
import com.kmab.deft.core.model.TrackingPreferences
import com.kmab.deft.tracking.StatsHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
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
    if (current != null && settings != null) StatsContent(current, settings, today, onOpenGoals)
}

private enum class Range { WEEK, MONTH, YEAR, ALL, CUSTOM }

@Composable
internal fun StatsContent(
    history: StatsHistory,
    preferences: TrackingPreferences,
    today: LocalDate,
    onOpenGoals: () -> Unit,
) {
    var range by rememberSaveable { mutableStateOf(Range.MONTH) }
    var customStart by rememberSaveable { mutableStateOf(today.withDayOfMonth(1).toEpochDay()) }
    var customEnd by rememberSaveable { mutableStateOf(today.toEpochDay()) }
    var pickingDates by rememberSaveable { mutableStateOf(false) }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState()
    if (reviewing) {
        BackHandler { reviewing = false }
        YearReviewScreen(history, preferences, today.year) { reviewing = false }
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
    Column(Modifier.verticalScroll(scroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Range.entries.forEach { option ->
                FilterChip(option.name.lowercase(), option == range, {
                    if (option == Range.CUSTOM) pickingDates = true else range = option
                })
            }
        }
        key(history, today, start, end, preferences) {
            val result by produceState<Dashboard?>(null) {
                value =
                    withContext(Dispatchers.Default) {
                        Dashboard(
                            history.summary(start, end, preferences.streakMinutes),
                            history.goals(today, preferences.annualBookGoal, preferences.dailyMinutesGoal),
                        )
                    }
            }
            result?.let { dashboard ->
                val summary = dashboard.summary
                if (dashboard.empty) {
                    if (range == Range.CUSTOM) Text("$start – $end", style = DeftTypography.mono)
                    EmptyPeriod(history.sessions.isEmpty() && history.readThroughs.isEmpty())
                } else {
                    DashboardCharts(summary, start, end)
                }
                GoalSection(preferences, dashboard.goals, onOpenGoals)
                DeftButton("year in review", { reviewing = true }, Modifier.fillMaxWidth(), DeftButtonStyle.Secondary)
            }
        }
    }
}

private const val DATE_REFRESH_MILLIS = 60_000L

@Composable
private fun EmptyPeriod(noHistory: Boolean) {
    if (noHistory) {
        Text("no sessions yet.", style = DeftTypography.headline)
        Text("Open a book. The clock starts itself.")
    } else {
        Text("no reading in this range.", style = DeftTypography.headline)
    }
}

private fun Range.startDate(
    today: LocalDate,
    customStart: Long,
): LocalDate? =
    when (this) {
        Range.WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        Range.MONTH -> today.withDayOfMonth(1)
        Range.YEAR -> today.withDayOfYear(1)
        Range.ALL -> null
        Range.CUSTOM -> LocalDate.ofEpochDay(customStart)
    }
