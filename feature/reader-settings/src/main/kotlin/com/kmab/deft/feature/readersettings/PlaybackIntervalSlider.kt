package com.kmab.deft.feature.readersettings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.kmab.deft.core.model.ReaderPreferences
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

@Composable
fun PlaybackIntervalSlider(
    scroll: Boolean,
    seconds: Int,
    onFinish: (() -> Unit)? = null,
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
            onValueChangeFinished = onFinish,
            onValueChange = { change(max.pow(it.toDouble()).roundToInt().coerceIn(range)) },
            modifier = Modifier.fillMaxWidth().testTag("playbackInterval").semantics { stateDescription = description },
        )
    }
}

@Composable
internal fun SavedIntervalSlider(
    scroll: Boolean,
    seconds: Int,
    save: (Int) -> Unit,
) {
    var value by remember(seconds) { mutableIntStateOf(seconds) }
    PlaybackIntervalSlider(scroll, value, onFinish = { save(value) }) { value = it }
}
