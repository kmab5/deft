package com.kmab.deft.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.LocalDeftColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun CompactYearHeatmap(
    year: Int,
    seconds: Map<LocalDate, Long>,
    finishes: Map<LocalDate, Int>,
    modifier: Modifier = Modifier,
) {
    val buckets = remember(year, seconds, finishes) { yearBuckets(year, seconds, finishes) }
    val peak = buckets.maxOf { it.seconds }.coerceAtLeast(1L)
    val shape = RoundedCornerShape(2.dp)
    val outline = LocalDeftColors.current.finishedText
    val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    Column(modifier.aspectRatio(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(GRID_SIDE) { row ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(GRID_SIDE) { column ->
                    val index = row * GRID_SIDE + column
                    val bucket = buckets[index]
                    val label =
                        "${index + 1}%: ${bucket.start.format(dateFormat)} – ${bucket.end.format(dateFormat)}, " +
                            "${duration(bucket.seconds)}, ${bucket.finishes} finished"
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(heatColor(bucket.seconds.toFloat() / peak), shape)
                            .then(if (bucket.finishes > 0) Modifier.border(1.dp, outline, shape) else Modifier)
                            .semantics { contentDescription = label },
                    )
                }
            }
        }
    }
}
