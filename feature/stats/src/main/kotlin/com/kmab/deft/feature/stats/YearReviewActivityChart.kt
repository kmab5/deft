package com.kmab.deft.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.tracking.YearReview
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun YearActivity(review: YearReview) {
    val months =
        remember(review) {
            review.summary.secondsByDate.entries.groupBy { it.key.month }.mapValues { month ->
                month.value.sumOf { it.value }
            }
        }
    val maximum = months.values.maxOrNull()?.takeIf { it > 0 } ?: return
    val c = LocalDeftColors.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().height(44.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Month.values().forEach { month ->
                val time = months[month] ?: 0L
                val barColor = if (month == review.busiestMonth) c.accent else c.accent.copy(alpha = .45f)
                val label = month.getDisplayName(TextStyle.FULL, Locale.getDefault())
                Box(
                    Modifier
                        .weight(1f)
                        .align(Alignment.Bottom)
                        .height((44.dp * (time.toFloat() / maximum)).coerceAtLeast(2.dp))
                        .background(barColor, RoundedCornerShape(2.dp))
                        .clearAndSetSemantics {
                            contentDescription =
                                "$label, ${duration(time)}"
                        },
                )
            }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf(Month.JANUARY, Month.APRIL, Month.JULY, Month.OCTOBER).forEach { month ->
                Text(
                    month.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    Modifier.weight(1f),
                    color = c.muted,
                    style = DeftTypography.monoSmall,
                )
            }
        }
    }
}
