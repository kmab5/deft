package com.kmab.deft.feature.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.core.model.YearReviewDetail
import com.kmab.deft.core.model.YearReviewMetric
import com.kmab.deft.core.model.YearReviewStyle

internal val YearReviewMetric.overviewMetric: OverviewMetric get() =
    when (this) {
        YearReviewMetric.TIME -> OverviewMetric.TIME
        YearReviewMetric.BOOKS -> OverviewMetric.BOOKS
        YearReviewMetric.PAGES -> OverviewMetric.PAGES
        YearReviewMetric.STREAK -> OverviewMetric.LONGEST_STREAK
    }

internal val YearReviewDetail.label: String get() =
    when (this) {
        YearReviewDetail.CALENDAR -> "Reading calendar"
        YearReviewDetail.TOP_RATED -> "Top rated"
        YearReviewDetail.LONGEST_BOOK -> "Longest book"
        YearReviewDetail.AUTHOR -> "Most-read author"
        YearReviewDetail.BUSIEST_MONTH -> "Busiest month"
        YearReviewDetail.FAVORITE_HOUR -> "Favorite time of day"
    }

internal val bookDetails = listOf(YearReviewDetail.TOP_RATED, YearReviewDetail.LONGEST_BOOK, YearReviewDetail.AUTHOR)
internal val rhythmDetails = listOf(YearReviewDetail.BUSIEST_MONTH, YearReviewDetail.FAVORITE_HOUR)

@Composable
internal fun YearReviewOptions(
    style: YearReviewStyle,
    change: (YearReviewStyle) -> Unit,
    onDone: () -> Unit,
) {
    val metrics = style.visibleMetrics
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Customize year in review", style = DeftTypography.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Choose what appears in your review and shared image.", style = DeftTypography.body)
                SectionSwitch("Compact mode", style.compact) { change(style.copy(compact = it)) }
                Text("Overview", style = DeftTypography.title)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    YearReviewMetric.entries.forEach { metric ->
                        val shown = metric in metrics
                        val name = metric.overviewMetric.label.replaceFirstChar(Char::uppercase)
                        val label = if (metric == YearReviewMetric.BOOKS) "Books finished" else name
                        ReviewChoice(label, shown, !shown || metrics.size > 1) {
                            val hidden = if (shown) style.hiddenMetrics + metric else style.hiddenMetrics - metric
                            val updated = style.copy(hiddenMetrics = hidden)
                            change(updated.copy(featured = requireNotNull(updated.highlighted)))
                        }
                    }
                }
                DetailChoices(listOf(YearReviewDetail.CALENDAR), style, change)
                SectionSwitch("Books and authors", style.books) { change(style.copy(books = it)) }
                if (style.books) DetailChoices(bookDetails, style, change)
                SectionSwitch("Reading rhythm", style.rhythm) { change(style.copy(rhythm = it)) }
                if (style.rhythm) DetailChoices(rhythmDetails, style, change)
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Done") } },
    )
}

@Composable
private fun SectionSwitch(
    label: String,
    selected: Boolean,
    change: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(
                top = 4.dp,
            ).toggleable(value = selected, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = DeftTypography.title)
        Switch(checked = selected, onCheckedChange = null)
    }
}

@Composable
private fun DetailChoices(
    details: List<YearReviewDetail>,
    style: YearReviewStyle,
    change: (YearReviewStyle) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        details.forEach { detail ->
            val shown = detail !in style.hiddenDetails
            ReviewChoice(detail.label, shown) {
                val hidden = if (shown) style.hiddenDetails + detail else style.hiddenDetails - detail
                change(style.copy(hiddenDetails = hidden))
            }
        }
    }
}

@Composable
private fun ReviewChoice(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    change: () -> Unit,
) {
    FilterChip(
        selected = selected,
        enabled = enabled,
        onClick = change,
        label = { Text(label) },
        leadingIcon =
            if (selected) {
                { Icon(DeftActionIcons.Check, null, tint = LocalDeftColors.current.accentText) }
            } else {
                null
            },
    )
}
