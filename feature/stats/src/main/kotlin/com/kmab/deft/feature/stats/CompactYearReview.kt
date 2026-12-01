package com.kmab.deft.feature.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.core.model.YearReviewDetail
import com.kmab.deft.core.model.YearReviewMetric
import com.kmab.deft.core.model.YearReviewStyle
import com.kmab.deft.tracking.StatsBook
import com.kmab.deft.tracking.YearReview
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun CompactYearReview(
    review: YearReview,
    year: Int,
    style: YearReviewStyle,
    feature: (YearReviewMetric) -> Unit,
) {
    val c = LocalDeftColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = c.surface,
        contentColor = c.text,
        border = BorderStroke(1.dp, c.line),
        shape = RoundedCornerShape(12.dp),
    ) {
        BoxWithConstraints(Modifier.padding(12.dp)) {
            val wide = maxWidth >= 660.dp
            val highlights = review.compactHighlights(style)
            val calendar = YearReviewDetail.CALENDAR !in style.hiddenDetails
            val hasActivity = calendar || highlights.isNotEmpty()
            val ranked = style.books && YearReviewDetail.TOP_RATED !in style.hiddenDetails
            val columns = (maxWidth / (112.dp * LocalDensity.current.fontScale)).toInt().coerceAtLeast(1)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("The reading year", Modifier.weight(1f).semantics { heading() }, style = DeftTypography.title)
                    Text("Deft · $year", style = DeftTypography.mono, color = c.accentText)
                }
                CompactTotals(review, style, columns, feature)
                if (wide && ranked && hasActivity) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f)) { CompactActivity(review, year, calendar, highlights) }
                        Column(Modifier.weight(1f)) { CompactRankings(review.topRatedBooks) }
                    }
                } else {
                    if (hasActivity) CompactActivity(review, year, calendar, highlights)
                    if (ranked) CompactRankings(review.topRatedBooks)
                }
            }
        }
    }
}

@Composable
private fun CompactTotals(
    review: YearReview,
    style: YearReviewStyle,
    columns: Int,
    feature: (YearReviewMetric) -> Unit,
) {
    val metrics = style.visibleMetrics
    val count = if (metrics.size > columns && columns > 1) (metrics.size + 1) / 2 else columns
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        metrics.chunked(count).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { metric ->
                    val tile = metric.overviewMetric
                    val active = metric == style.highlighted
                    val ink = tile.ink()
                    Surface(
                        onClick = { feature(metric) },
                        modifier =
                            Modifier.weight(1f).semantics {
                                role = Role.RadioButton
                                selected = active
                                contentDescription = "Highlight ${tile.label}"
                            },
                        color = if (active) ink.copy(alpha = .12f) else LocalDeftColors.current.surface2,
                        shape = RoundedCornerShape(8.dp),
                        border = if (active) BorderStroke(1.dp, ink) else null,
                    ) {
                        Column(Modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 4.dp)) {
                            Text(tile.value(review.summary), style = DeftTypography.statMedium, color = ink)
                            Text(tile.label, style = DeftTypography.label)
                        }
                    }
                }
                if (row.size < count && metrics.size > count) {
                    Spacer(Modifier.weight((count - row.size).toFloat()))
                }
            }
        }
    }
}

private fun YearReview.compactHighlights(style: YearReviewStyle): List<Pair<String, String>> {
    val values =
        buildMap {
            if (style.books) {
                put(YearReviewDetail.LONGEST_BOOK, longestBook)
                put(YearReviewDetail.AUTHOR, mostReadAuthor)
            }
            if (style.rhythm) {
                put(YearReviewDetail.BUSIEST_MONTH, busiestMonth?.getDisplayName(TextStyle.FULL, Locale.getDefault()))
                put(YearReviewDetail.FAVORITE_HOUR, favoriteHour?.let(::hourLabel))
            }
        }
    return values.filterKeys { it !in style.hiddenDetails }.map { (detail, value) -> detail.label to (value ?: "—") }
}

@Composable
private fun CompactActivity(
    review: YearReview,
    year: Int,
    calendar: Boolean,
    highlights: List<Pair<String, String>>,
) {
    val map: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Reading calendar", style = DeftTypography.label)
            CompactYearHeatmap(
                year,
                review.summary.secondsByDate,
                review.summary.finishesByDate,
                Modifier.width(110.dp),
            )
            Text("1 tile = 1% of year", style = DeftTypography.monoSmall, color = LocalDeftColors.current.muted)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (calendar && highlights.isNotEmpty() && maxWidth >= 232.dp * LocalDensity.current.fontScale) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(116.dp)) { map() }
                Column(Modifier.weight(1f)) { CompactHighlights(highlights) }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (calendar) map()
                if (highlights.isNotEmpty()) CompactHighlights(highlights)
            }
        }
    }
}

@Composable
private fun CompactHighlights(highlights: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        highlights.forEach { (label, value) ->
            Column {
                Text(label, style = DeftTypography.cardTitle, color = LocalDeftColors.current.muted)
                Text(value, style = DeftTypography.label)
            }
        }
    }
}

@Composable
private fun CompactRankings(books: List<StatsBook>) {
    val c = LocalDeftColors.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider(color = c.line)
        SectionTitle("Top rated", DeftActionIcons.Trophy)
        if (books.isEmpty()) Text("No rated books", style = DeftTypography.label, color = c.muted)
        books.forEach { book ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(book.title, Modifier.weight(1f), style = DeftTypography.label)
                book.rating?.let { Text("★ $it", style = DeftTypography.mono, color = c.accentText) }
            }
        }
    }
}
