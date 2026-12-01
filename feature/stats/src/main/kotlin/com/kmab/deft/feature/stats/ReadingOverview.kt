package com.kmab.deft.feature.stats

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftIcons
import com.kmab.deft.tracking.StatsSummary
import kotlin.math.roundToInt

@Composable
internal fun Overview(summary: StatsSummary) {
    var order by rememberSaveable {
        val dashboard = OverviewMetric.entries.filterNot { it == OverviewMetric.LONGEST_STREAK }
        mutableStateOf(ArrayList(dashboard.map { it.ordinal }))
    }
    val highlight: (Int) -> Unit = { slot ->
        order = ArrayList(order).apply { java.util.Collections.swap(this, 0, slot) }
    }
    StatsPanel {
        SectionTitle("Reading overview", DeftIcons.Books)
        OverviewTiles(order.map(OverviewMetric.entries::get), summary) { metric ->
            highlight(order.indexOf(metric.ordinal))
        }
        HorizontalDivider(color = LocalDeftColors.current.line)
        ValueRow("Longest streak in range", days(summary.longestStreak))
        ValueRow("Average speed", speed(summary.pagesPerHour))
        ValueRow("Abandoned rate", summary.abandonedRate?.let { "${(it * PERCENT).roundToInt()}%" } ?: "—")
    }
}

@Composable
internal fun OverviewTiles(
    order: List<OverviewMetric>,
    summary: StatsSummary,
    animate: Boolean = true,
    highlight: (OverviewMetric) -> Unit,
) {
    MetricTransition(order.first(), animate) { FeaturedMetric(it, summary, animate) }
    if (order.size == 1) return
    if (LocalDensity.current.fontScale > LARGE_TEXT_SCALE) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (slot in 1..order.lastIndex) {
                MetricButton(order[slot], summary, { highlight(order[slot]) }, Modifier.fillMaxWidth(), animate)
            }
        }
    } else {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (slot in 1..order.lastIndex) {
                MetricButton(
                    order[slot],
                    summary,
                    { highlight(order[slot]) },
                    Modifier.weight(1f).fillMaxHeight(),
                    animate,
                )
            }
        }
    }
}

@Composable
private fun MetricTransition(
    metric: OverviewMetric,
    animate: Boolean,
    content: @Composable (OverviewMetric) -> Unit,
) {
    if (animate) {
        AnimatedContent(metric, label = "Metric selection") { content(it) }
    } else {
        content(metric)
    }
}

@Composable
private fun FeaturedMetric(
    metric: OverviewMetric,
    summary: StatsSummary,
    animate: Boolean,
) {
    val c = LocalDeftColors.current
    val ink = metric.ink()
    Row(
        Modifier.fillMaxWidth().background(ink.copy(alpha = .10f), RoundedCornerShape(12.dp)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(metric.label, style = DeftTypography.label, color = c.text)
            Text(metric.value(summary), style = DeftTypography.display, color = ink)
        }
        val enter = remember(metric, animate) { Animatable(if (animate) 0f else 1f) }
        LaunchedEffect(metric, animate) { if (animate) enter.animateTo(1f, tween(FEATURE_ANIMATION_MS)) }
        Box(Modifier.size(48.dp).background(ink.copy(alpha = .14f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(
                metric.icon,
                null,
                Modifier.size(28.dp).graphicsLayer {
                    val remaining = 1f - enter.value
                    when (metric) {
                        OverviewMetric.TIME -> rotationZ = -CLOCK_SWEEP * remaining
                        OverviewMetric.BOOKS -> {
                            scaleX = 1f - remaining / 2
                            scaleY = scaleX
                        }
                        OverviewMetric.PAGES -> {
                            rotationY = PAGE_SWEEP * remaining
                            cameraDistance = CAMERA_DISTANCE * density
                        }
                        OverviewMetric.STREAK, OverviewMetric.LONGEST_STREAK -> {
                            translationY = size.height * remaining / 2
                            alpha = enter.value
                        }
                    }
                },
                tint = ink,
            )
        }
    }
}

@Composable
private fun MetricButton(
    metric: OverviewMetric,
    summary: StatsSummary,
    select: () -> Unit,
    modifier: Modifier,
    animate: Boolean,
) {
    val c = LocalDeftColors.current
    Surface(
        onClick = select,
        modifier = modifier.semantics { contentDescription = "Highlight ${metric.label}" },
        color = c.surface2,
        shape = RoundedCornerShape(10.dp),
        shadowElevation = 1.dp,
        border = BorderStroke(1.dp, c.line),
    ) {
        MetricTransition(metric, animate) { item ->
            if (LocalDensity.current.fontScale > LARGE_TEXT_SCALE) {
                Row(
                    Modifier.fillMaxWidth().padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(item.icon, null, Modifier.size(18.dp), tint = item.ink())
                    Text(item.label, Modifier.weight(1f), style = DeftTypography.label, color = c.muted)
                    Text(item.value(summary), style = DeftTypography.statMedium, color = c.text)
                }
            } else {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(item.icon, null, Modifier.size(18.dp), tint = item.ink())
                    Text(item.value(summary), style = DeftTypography.statMedium, color = c.text)
                    Text(item.label, style = DeftTypography.label, color = c.muted)
                }
            }
        }
    }
}

internal const val LARGE_TEXT_SCALE = 1.3f
private const val FEATURE_ANIMATION_MS = 320
private const val CLOCK_SWEEP = 60f
private const val PAGE_SWEEP = 75f
private const val CAMERA_DISTANCE = 12f
private const val PERCENT = 100
