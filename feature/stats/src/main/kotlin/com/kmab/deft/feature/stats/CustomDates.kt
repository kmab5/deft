package com.kmab.deft.feature.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneOffset
import java.time.format.DateTimeParseException

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun CustomDates(
    start: LocalDate,
    end: LocalDate,
    onDismiss: () -> Unit,
    onApply: (LocalDate, LocalDate) -> Unit,
) {
    var from by rememberSaveable { mutableStateOf(start.toString()) }
    var through by rememberSaveable { mutableStateOf(end.toString()) }
    val first = parsedDate(from)
    val last = parsedDate(through)
    var selecting by rememberSaveable { mutableStateOf<String?>(null) }
    val ordered = first != null && last != null && first <= last
    if (selecting != null) {
        val day = if (selecting == "start") first ?: start else last ?: end
        StatsDatePicker(day, onDismiss = { selecting = null }) { date ->
            if (selecting == "start") from = date.toString() else through = date.toString()
            selecting = null
        }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("custom range") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Choose dates on the calendar or enter YYYY-MM-DD.")
                OutlinedTextField(
                    from,
                    { from = it },
                    label = { Text("start date") },
                    trailingIcon = {
                        IconButton(onClick = { selecting = "start" }) {
                            Icon(DeftActionIcons.Calendar, "choose start date")
                        }
                    },
                    singleLine = true,
                    isError = first == null,
                )
                OutlinedTextField(
                    through,
                    { through = it },
                    label = { Text("end date") },
                    trailingIcon = {
                        IconButton(onClick = { selecting = "end" }) {
                            Icon(DeftActionIcons.Calendar, "choose end date")
                        }
                    },
                    singleLine = true,
                    isError = !ordered,
                )
                if (first != null && last != null && first > last) Text("End date must be on or after start date.")
            }
        },
        confirmButton = {
            TextButton(onClick = { if (first != null && last != null) onApply(first, last) }, enabled = ordered) {
                Text("apply")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("cancel") } },
    )
}

private fun parsedDate(input: String): LocalDate? =
    try {
        LocalDate.parse(input).takeIf { it.year in 1..LAST_FOUR_DIGIT_YEAR }
    } catch (_: DateTimeParseException) {
        null
    }

private const val LAST_FOUR_DIGIT_YEAR = 9999

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StatsDatePicker(
    day: LocalDate,
    start: LocalDate = LocalDate.of(1, 1, 1),
    end: LocalDate = LocalDate.of(LAST_FOUR_DIGIT_YEAR, Month.DECEMBER, Month.DECEMBER.maxLength()),
    onDismiss: () -> Unit,
    choose: (LocalDate) -> Unit,
) {
    val allowed =
        remember(start, end) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    Instant.ofEpochMilli(utcTimeMillis).atOffset(ZoneOffset.UTC).toLocalDate() in start..end
            }
        }
    val picker =
        rememberDatePickerState(
            initialSelectedDateMillis = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            yearRange = start.year..end.year,
            selectableDates = allowed,
        )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                picker.selectedDateMillis?.let { millis ->
                    choose(Instant.ofEpochMilli(millis).atOffset(ZoneOffset.UTC).toLocalDate())
                }
            }, enabled = picker.selectedDateMillis != null) { Text("choose date") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("cancel") } },
    ) { DatePicker(picker) }
}
