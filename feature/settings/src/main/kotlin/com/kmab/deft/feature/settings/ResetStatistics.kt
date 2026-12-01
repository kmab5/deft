package com.kmab.deft.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftNoticeKind
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftNoticeState
import com.kmab.deft.core.model.StatGroup
import kotlinx.coroutines.launch

@Composable
internal fun ResetStatistics(reset: suspend (Set<StatGroup>) -> Boolean) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    var saving by androidx.compose.runtime.remember { mutableStateOf(false) }
    val notices = LocalDeftNoticeState.current
    val scope = rememberCoroutineScope()
    PreferenceCard {
        Text("Reading statistics", style = DeftTypography.title)
        Text("Start selected counters again while keeping your books and reading history.", style = DeftTypography.body)
        DeftButton("Reset statistics", { choosing = true }, style = DeftButtonStyle.Secondary)
    }
    if (choosing) {
        ResetDialog(saving, { if (!saving) choosing = false }) { groups ->
            if (!saving) {
                saving = true
                scope.launch {
                    try {
                        if (reset(groups)) {
                            choosing = false
                            notices?.show("Statistics reset", DeftNoticeKind.Success)
                        }
                    } finally {
                        saving = false
                    }
                }
            }
        }
    }
}

@Composable
private fun ResetDialog(
    saving: Boolean,
    close: () -> Unit,
    confirm: (Set<StatGroup>) -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val all = StatGroup.entries
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Reset statistics?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Selected counters start again now. Your session history stays available.",
                )
                val allSelected = selected.size == all.size
                TextButton(
                    onClick = { selected = if (allSelected) arrayListOf() else ArrayList(all.map { it.name }) },
                ) {
                    Text(if (allSelected) "Clear selection" else "Select all")
                }
                all.forEach { group ->
                    val checked = group.name in selected
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox) {
                            selected = ArrayList(if (it) selected + group.name else selected - group.name)
                        },
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked, onCheckedChange = null)
                        Text(group.label())
                    }
                }
            }
        },
        dismissButton = { TextButton(close, enabled = !saving) { Text("Cancel") } },
        confirmButton = {
            TextButton(
                onClick = { confirm(selected.map(StatGroup::valueOf).toSet()) },
                enabled =
                    selected.isNotEmpty() && !saving,
            ) {
                Text("Reset selected")
            }
        },
    )
}

private fun StatGroup.label(): String =
    when (this) {
        StatGroup.TIME -> "Reading time and sessions"
        StatGroup.PACE -> "Pages and reading speed"
        StatGroup.FINISHES -> "Book completions and outcomes"
        StatGroup.STREAKS -> "Reading streaks"
        StatGroup.RECORDS -> "Personal bests"
    }
