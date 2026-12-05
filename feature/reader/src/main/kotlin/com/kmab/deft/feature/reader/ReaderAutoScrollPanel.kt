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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.core.model.ReaderPreferences
import kotlin.math.ln
import kotlin.math.pow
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
    var custom by rememberSaveable { mutableStateOf(preferences.autoScrollSeconds) }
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
            PlaybackIntervalSlider(preferences.scroll, custom) { custom = it }
        }
        Button(
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val pace =
                    if (measuredSelected) {
                        AutoScrollPace(SECONDS_PER_HOUR / rate, measured = true)
                    } else {
                        AutoScrollPace(custom.toDouble())
                    }
                start(pace, custom)
            },
        ) {
            Icon(DeftActionIcons.Play, null, Modifier.size(18.dp))
            Text(if (preferences.scroll) "Start scrolling" else "Start turning pages", Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
internal fun PlaybackIntervalSlider(
    scroll: Boolean,
    seconds: Int,
    change: (Int) -> Unit,
) {
    val range = ReaderPreferences.AUTO_SCROLL_RANGE
    val max = range.last.toDouble()
    val unit = if (scroll) "screen" else "page"
    val description = "$seconds seconds per $unit"
    Column {
        Text(description, style = MaterialTheme.typography.titleSmall)
        // A log scale leaves room for fine control at common intervals while retaining the full hour.
        Slider(
            value = (ln(seconds.coerceIn(range).toDouble()) / ln(max)).toFloat(),
            onValueChange = { change(max.pow(it.toDouble()).roundToInt().coerceIn(range)) },
            modifier = Modifier.fillMaxWidth().testTag("playbackInterval").semantics { stateDescription = description },
        )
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
