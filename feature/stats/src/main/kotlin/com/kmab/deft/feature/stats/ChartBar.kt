package com.kmab.deft.feature.stats

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import kotlin.math.roundToInt

internal data class ChartBar(
    val label: String,
    val value: Long,
    val display: String,
)

@Composable
internal fun BarChart(
    title: String,
    bars: List<ChartBar>,
) {
    val c = LocalDeftColors.current
    val active = remember(bars) { bars.filter { it.value > 0 } }
    var selected by remember(bars) { mutableStateOf<ChartBar?>(null) }
    var expanded by remember(bars) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (active.isEmpty()) {
            Text("No ${title.lowercase()} data in this range.", style = DeftTypography.body, color = c.muted)
        } else {
            val maximum = active.maxOf { it.value }.toFloat()
            val total = active.sumOf { it.value.toDouble() }
            val visible = if (expanded) active else active.take(PREVIEW_BARS)
            visible.forEach { bar ->
                val fraction by animateFloatAsState(bar.value / maximum, label = "chart value")
                val shape = RoundedCornerShape(4.dp)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .clickable(role = Role.Button) { selected = if (selected == bar) null else bar }
                        .semantics { contentDescription = "${bar.label}, ${bar.display}" }
                        .heightIn(min = 48.dp)
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(bar.label, Modifier.weight(1f), style = DeftTypography.label, color = c.text)
                        Text(bar.display, style = DeftTypography.mono, color = c.muted)
                    }
                    Box(
                        Modifier
                            .padding(top = 5.dp)
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(shape)
                            .background(c.surface2),
                    ) {
                        Box(Modifier.fillMaxWidth(fraction).height(5.dp).background(c.accent, shape))
                    }
                    if (selected == bar) {
                        Text(
                            "${(bar.value / total * PERCENT).roundToInt()}% of total",
                            style = DeftTypography.mono,
                            color = c.accentText,
                        )
                    }
                }
            }
            if (active.size > PREVIEW_BARS) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Show fewer" else "Show all ${active.size}")
                }
            }
        }
    }
}

private const val PERCENT = 100
private const val PREVIEW_BARS = 6

internal fun duration(seconds: Long): String {
    val hours = seconds / SECONDS_PER_HOUR
    val minutes = seconds % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        seconds in 1 until SECONDS_PER_MINUTE -> "${seconds}s"
        else -> "${minutes}m"
    }
}

internal const val SECONDS_PER_MINUTE = 60L
private const val SECONDS_PER_HOUR = 3600L
