package com.kmab.deft.feature.stats

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.tracking.ReadingDay
import com.kmab.deft.tracking.StatsHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun ReviewMonthDetails(
    month: YearMonth,
    history: StatsHistory,
    close: () -> Unit,
) {
    val rows by produceState<Map<LocalDate, ReadingDay>?>(null, history, month) {
        value = withContext(Dispatchers.Default) { history.calendar(month.atDay(1), month.atEndOfMonth()) }
    }
    var selected by rememberSaveable(month) { mutableStateOf<Long?>(null) }
    val day = selected?.let(LocalDate::ofEpochDay)
    if (day != null) {
        DailyStatsSheet(history, day, maxOf(day, LocalDate.now()), { selected = it.toEpochDay() }) { selected = null }
    } else {
        AlertDialog(
            onDismissRequest = close,
            title = { Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), style = DeftTypography.title) },
            text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    val reading = rows
                    if (reading == null) {
                        LoadingStats()
                    } else if (reading.isEmpty()) {
                        Text("No reading this month", style = DeftTypography.body)
                    } else {
                        reading.toSortedMap().forEach { (date, details) ->
                            TextButton(onClick = { selected = date.toEpochDay() }, modifier = Modifier.fillMaxWidth()) {
                                ValueRow(
                                    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                                    "${duration(details.seconds)} · ${details.finishes} finished",
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = close) { Text("Done") } },
        )
    }
}
