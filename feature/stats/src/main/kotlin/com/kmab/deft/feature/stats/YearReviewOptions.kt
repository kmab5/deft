package com.kmab.deft.feature.stats

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.model.YearReviewMetric
import com.kmab.deft.tracking.StatsSummary

internal val YearReviewMetric.label: String get() =
    when (this) {
        YearReviewMetric.TIME -> "Time read"
        YearReviewMetric.BOOKS -> "Books finished"
        YearReviewMetric.PAGES -> "Pages read"
    }

internal fun YearReviewMetric.value(summary: StatsSummary): String =
    when (this) {
        YearReviewMetric.TIME -> duration(summary.activeSeconds)
        YearReviewMetric.BOOKS -> summary.finished.toString()
        YearReviewMetric.PAGES -> summary.pages.toString()
    }

@Composable
internal fun YearReviewOptions(
    featured: YearReviewMetric,
    onFeature: (YearReviewMetric) -> Unit,
    books: Boolean,
    showBooks: (Boolean) -> Unit,
    rhythm: Boolean,
    showRhythm: (Boolean) -> Unit,
    onDone: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Customize year in review", style = DeftTypography.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OptionLabel("Featured statistic")
                Column(Modifier.selectableGroup()) {
                    YearReviewMetric.entries.forEach { metric ->
                        val selected = metric == featured
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(selected, role = Role.RadioButton) { onFeature(metric) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected, onClick = null)
                            Text(metric.label, Modifier.padding(start = 12.dp))
                        }
                    }
                }
                OptionLabel("Include in review and shared image")
                ReviewSectionChoice("Books and authors", books, showBooks)
                ReviewSectionChoice("Reading rhythm", rhythm, showRhythm)
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Done") } },
    )
}

@Composable
private fun OptionLabel(label: String) {
    Text(label, Modifier.padding(vertical = 8.dp), color = LocalDeftColors.current.muted, style = DeftTypography.label)
}

@Composable
private fun ReviewSectionChoice(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(
                min = 48.dp,
            ).toggleable(checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null)
        Text(label, Modifier.padding(start = 12.dp))
    }
}
