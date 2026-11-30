package com.kmab.deft.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.ceil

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
    val colors = LocalDeftColors.current
    var selected by remember(bars) { mutableStateOf<ChartBar?>(null) }
    val maximum = bars.maxOfOrNull { it.value }?.coerceAtLeast(1) ?: 1
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = DeftTypography.title)
        if (bars.none { it.value > 0 }) {
            Text("no data in this range", style = DeftTypography.mono, color = colors.muted)
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(bars) { bar ->
                    Column(
                        Modifier
                            .clickable(role = Role.Button) { selected = bar }
                            .semantics {
                                contentDescription = "${bar.label}, ${bar.display}"
                            }.padding(horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.height(BAR_HEIGHT.dp).width(40.dp), contentAlignment = Alignment.BottomCenter) {
                            Box(
                                Modifier
                                    .width(24.dp)
                                    .height((BAR_HEIGHT * bar.value / maximum).dp)
                                    .background(
                                        if (bar ==
                                            selected
                                        ) {
                                            colors.accentText
                                        } else {
                                            colors.accent
                                        },
                                        RoundedCornerShape(2.dp),
                                    ),
                            )
                        }
                        HorizontalDivider(color = colors.line, modifier = Modifier.width(40.dp))
                        Text(bar.label, color = colors.muted, style = DeftTypography.monoSmall)
                    }
                }
            }
            selected?.let { Text("${it.label} · ${it.display}", style = DeftTypography.mono) }
        }
    }
}

@Composable
internal fun ReadingCalendar(
    start: LocalDate,
    end: LocalDate,
    seconds: Map<LocalDate, Long>,
) {
    val colors = LocalDeftColors.current
    val firstMonday = start.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val weeks = ChronoUnit.WEEKS.between(firstMonday, end).toInt() + 1
    val maximum = seconds.values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    var selected by remember(start, end) { mutableStateOf<LocalDate?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("reading calendar", style = DeftTypography.title)
        Text("$start – $end", style = DeftTypography.mono, color = colors.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                    Text(it, Modifier.height(12.dp), style = DeftTypography.monoSmall, color = colors.muted)
                }
            }
            key(start, end) {
                LazyRow(
                    state = rememberLazyListState(initialFirstVisibleItemIndex = weeks - 1),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    items(weeks) { week ->
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            val monday = firstMonday.plusWeeks(week.toLong())
                            repeat(DayOfWeek.values().size) { offset ->
                                val day = monday.plusDays(offset.toLong())
                                if (day in start..end) {
                                    val amount = seconds[day] ?: 0
                                    val level = ceil(HEAT_LEVELS.toDouble() * amount / maximum).toFloat() / HEAT_LEVELS
                                    Box(
                                        Modifier
                                            .size(12.dp)
                                            .background(lerp(colors.surface2, colors.accent, level))
                                            .clickable(role = Role.Button) { selected = day }
                                            .semantics {
                                                contentDescription = "$day, ${duration(amount)}"
                                            },
                                    )
                                } else {
                                    Spacer(Modifier.size(12.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        selected?.let { Text("$it · ${duration(seconds[it] ?: 0)}", style = DeftTypography.mono) }
    }
}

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

private const val BAR_HEIGHT = 64f
private const val HEAT_LEVELS = 4
