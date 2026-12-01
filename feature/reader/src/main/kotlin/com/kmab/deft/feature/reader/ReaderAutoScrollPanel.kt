package com.kmab.deft.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.core.model.ReaderPreferences
import kotlin.math.roundToInt

@Composable
internal fun ReaderAutoScrollPanel(
    preferences: ReaderPreferences,
    measured: Double?,
    chapterPositions: Int,
    start: (AutoScrollPace, Int) -> Unit,
) {
    val rate = measured?.takeIf { it.isFinite() && it > 0 && chapterPositions > 0 }
    var useMeasured by rememberSaveable { mutableStateOf(preferences.autoScrollMeasured) }
    val measuredSelected = useMeasured && rate != null
    var interval by rememberSaveable { mutableStateOf(preferences.autoScrollSeconds.toString()) }
    val custom = interval.toIntOrNull()?.takeIf { it in ReaderPreferences.AUTO_SCROLL_RANGE }
    val title = if (preferences.scroll) "Auto-scroll" else "Automatic page turns"
    Column(
        Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        PaceOptions(rate, measuredSelected, preferences.scroll) { useMeasured = it }
        AnimatedVisibility(!measuredSelected) {
            OutlinedTextField(
                value = interval,
                onValueChange = { interval = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(if (preferences.scroll) "Seconds per screen" else "Seconds per page") },
                supportingText = { Text("1–${ReaderPreferences.AUTO_SCROLL_RANGE.last} seconds (up to 1 hour)") },
                isError = interval.isNotEmpty() && custom == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
            )
        }
        Button(
            enabled = measuredSelected || custom != null,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val pace =
                    if (measuredSelected) {
                        AutoScrollPace(SECONDS_PER_HOUR / rate, measured = true)
                    } else {
                        custom?.let { AutoScrollPace(it.toDouble()) }
                    }
                if (pace != null) {
                    start(pace, custom ?: preferences.autoScrollSeconds)
                }
            },
        ) {
            Icon(DeftActionIcons.Play, null, Modifier.size(18.dp))
            Text(if (preferences.scroll) "Start scrolling" else "Start turning pages", Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun PaceOptions(
    rate: Double?,
    measuredSelected: Boolean,
    scroll: Boolean,
    chooseMeasured: (Boolean) -> Unit,
) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.selectableGroup()) {
            PaceOption(
                "Measured pace",
                rate?.let { "${it.roundToInt()} pages per hour" } ?: "Available after manual reading",
                measuredSelected,
                rate != null,
            ) { chooseMeasured(true) }
            HorizontalDivider()
            PaceOption(
                "Custom interval",
                if (scroll) "Set the time per screen" else "Set the time per page",
                !measuredSelected,
            ) { chooseMeasured(false) }
        }
    }
}

@Composable
private fun PaceOption(
    title: String,
    detail: String,
    selected: Boolean,
    enabled: Boolean = true,
    choose: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = choose)
            .heightIn(min = 56.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected, onClick = null, enabled = enabled)
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private const val SECONDS_PER_HOUR = 3600.0
