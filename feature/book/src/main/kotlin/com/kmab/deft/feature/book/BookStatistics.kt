package com.kmab.deft.feature.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftIcons
import com.kmab.deft.tracking.BookStats
import kotlin.math.roundToInt

@Composable
internal fun BookStatistics(metrics: BookStats) {
    DetailSection("reading statistics", DeftIcons.Stats) {
        Column(Modifier.padding(vertical = 8.dp)) {
            MetricRow("time read", durationLabel(metrics.activeSeconds))
            MetricRow("sessions", metrics.sessionCount.toString())
            MetricRow("average session", durationLabel(metrics.averageSessionSeconds))
            MetricRow("reading speed", metrics.pagesPerHour?.let { "${it.roundToInt()} pages/h" } ?: "unmeasured")
            MetricRow("estimated time left", metrics.estimatedSecondsLeft?.let(::durationLabel) ?: "unavailable")
            MetricRow("completed reads", metrics.readCount.toString())
        }
    }
}

@Composable
private fun MetricRow(
    label: String,
    value: String,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), style = DeftTypography.body)
        Text(value, style = DeftTypography.mono, color = LocalDeftColors.current.accentText)
    }
}
