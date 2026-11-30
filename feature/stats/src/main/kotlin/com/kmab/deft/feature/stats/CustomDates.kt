package com.kmab.deft.feature.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeParseException

@Composable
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
    val ordered = first != null && last != null && first <= last
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("custom range") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Enter dates as YYYY-MM-DD.")
                OutlinedTextField(
                    from,
                    { from = it },
                    label = { Text("start date") },
                    singleLine = true,
                    isError =
                        first == null,
                )
                OutlinedTextField(
                    through,
                    { through = it },
                    label = { Text("end date") },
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
