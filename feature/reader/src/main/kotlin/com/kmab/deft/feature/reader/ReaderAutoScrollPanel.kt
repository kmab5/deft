package com.kmab.deft.feature.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kmab.deft.core.model.ReaderPreferences
import kotlin.math.roundToInt

@Composable
internal fun ReaderAutoScrollPanel(
    model: ReaderViewModel,
    book: Long,
    chapterPositions: Int,
    start: (AutoScrollPace) -> Unit,
) {
    val measured by remember(model, book) { model.measuredPace(book) }.collectAsStateWithLifecycle(null)
    val preferences by model.preferences.collectAsStateWithLifecycle()
    var interval by rememberSaveable { mutableStateOf(preferences.autoScrollSeconds.toString()) }
    val custom = interval.toIntOrNull()?.takeIf { it in ReaderPreferences.AUTO_SCROLL_RANGE }
    Column(
        Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Auto-scroll", style = MaterialTheme.typography.headlineSmall)
        val rate = measured?.takeIf { it.isFinite() && it > 0 && chapterPositions > 0 }
        if (rate != null) {
            FilledTonalButton(onClick = { start(AutoScrollPace(SECONDS_PER_HOUR / rate, chapterPositions)) }) {
                Text("Start at measured pace · ${rate.roundToInt()} pages/hour")
            }
        } else {
            Text("Read manually to measure your pace, or choose an interval below.")
        }
        OutlinedTextField(
            value = interval,
            onValueChange = { interval = it },
            label = { Text("Seconds per screen (1–300)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
        )
        FilledTonalButton(
            enabled = custom != null,
            onClick = {
                custom?.let {
                    model.saveAutoScrollSeconds(it)
                    start(AutoScrollPace(it.toDouble()))
                }
            },
        ) { Text("Start at custom interval") }
    }
}

private const val SECONDS_PER_HOUR = 3600.0
