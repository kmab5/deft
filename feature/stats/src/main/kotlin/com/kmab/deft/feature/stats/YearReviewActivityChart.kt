package com.kmab.deft.feature.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.tracking.StatsSummary
import com.kmab.deft.tracking.YearReview
import java.time.Month
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.ceil

private const val WEEKDAYS = 7
private const val WEEKS = 6
private const val LEVELS = 4
private const val MONTH_COLUMNS = 3
private const val WIDE_COLUMNS = 6

@Composable
internal fun YearActivity(
    review: YearReview,
    year: Int,
    inspect: (Int) -> Unit,
) {
    val summary = review.summary
    val peak =
        remember(summary) {
            summary.secondsByDate.values
                .maxOrNull()
                ?.coerceAtLeast(1L) ?: 1L
        }
    StatsPanel {
        SectionTitle("Reading calendar", DeftActionIcons.Calendar)
        Text(
            "Color shows time read. Outlined days mark finished books.",
            style = DeftTypography.label,
            color = LocalDeftColors.current.muted,
        )
        BoxWithConstraints {
            val columns =
                when {
                    maxWidth >= 680.dp -> WIDE_COLUMNS
                    maxWidth < 250.dp || LocalDensity.current.fontScale > LARGE_TEXT_SCALE -> 2
                    else -> MONTH_COLUMNS
                }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Month.values().toList().chunked(columns).forEach { months ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        months.forEach { month ->
                            MonthMap(
                                YearMonth.of(year, month),
                                summary,
                                peak,
                                Modifier.weight(1f),
                            ) { inspect(month.value) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthMap(
    month: YearMonth,
    summary: StatsSummary,
    peak: Long,
    modifier: Modifier,
    open: () -> Unit,
) {
    val c = LocalDeftColors.current
    val first = month.atDay(1)
    val dates = remember(month) { (1..month.lengthOfMonth()).map(month::atDay) }
    val seconds = dates.sumOf { summary.secondsByDate[it] ?: 0L }
    val name = month.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
    val finishes = dates.sumOf { summary.finishesByDate[it] ?: 0 }
    Column(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(c.surface2)
            .clickable(role = Role.Button, onClickLabel = "Explore month", onClick = open)
            .semantics { contentDescription = "$name, ${duration(seconds)}, $finishes finished" }
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            month.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
            style = DeftTypography.label,
            color = c.text,
        )
        Canvas(Modifier.widthIn(max = 112.dp).fillMaxWidth().aspectRatio(WEEKDAYS.toFloat() / WEEKS)) {
            val pitch = size.width / WEEKDAYS
            val side = (pitch - 2.dp.toPx()).coerceAtLeast(1f)
            val corner = CornerRadius((side / 2).coerceAtMost(2.dp.toPx()))
            dates.forEach { day ->
                val index = first.dayOfWeek.value - 1 + day.dayOfMonth - 1
                val x = index % WEEKDAYS * pitch
                val y = index / WEEKDAYS * pitch
                val intensity = ceil((summary.secondsByDate[day] ?: 0L).toDouble() / peak * LEVELS).toFloat() / LEVELS
                drawRoundRect(lerp(c.line, c.accent, intensity), Offset(x, y), Size(side, side), corner)
                if ((summary.finishesByDate[day] ?: 0) > 0) {
                    drawRoundRect(c.finishedText, Offset(x, y), Size(side, side), corner, style = Stroke(1.dp.toPx()))
                }
            }
        }
    }
}
