package com.kmab.deft.data.exchange

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftSettingsTopBar
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Composable
internal fun ProfileRevisionScreen(
    history: Boolean,
    onBack: () -> Unit,
) {
    val vm = hiltViewModel<RevisionViewModel>()
    var confirming by remember { mutableStateOf(false) }
    val edited = rememberLauncherForActivityResult(OpenDocument()) { it?.let { uri -> vm.preview(uri, false) } }
    val original = rememberLauncherForActivityResult(OpenDocument()) { it?.let { uri -> vm.preview(uri, true) } }
    BackHandler(onBack = onBack)
    LaunchedEffect(history) { if (history) vm.loadHistory() }
    Column {
        DeftSettingsTopBar(if (history) "Undo metadata edits" else "Apply an edited profile") {
            IconButton(onClick = onBack) { Icon(DeftActionIcons.Back, "back") }
        }
        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (vm.message.isNotEmpty()) Text(vm.message, Modifier.padding(12.dp))
        if (history) {
            RevisionHistory(vm.history, !vm.busy, vm::revert)
        } else {
            val review = vm.review
            if (review == null) {
                Column(Modifier.padding(16.dp)) {
                    ImportPanel {
                        Text("Edited profile", style = DeftTypography.title)
                        Text("Choose the JSON containing your changes. You’ll review them before anything is applied.")
                        DeftButton(
                            "Choose edited JSON",
                            { edited.launch(arrayOf("*/*")) },
                            enabled = !vm.busy,
                            icon = DeftActionIcons.Folder,
                        )
                    }
                }
            } else {
                Column(Modifier.weight(1f)) {
                    RevisionRows(review, vm.selected, vm::choose, files = {
                        ImportPanel {
                            Text("Edited · ${vm.editedName}", style = DeftTypography.title)
                            if (review.original != null) Text("Original · ${vm.originalName}")
                            TextButton(
                                enabled = !vm.busy,
                                onClick = { edited.launch(arrayOf("*/*")) },
                            ) { Text("Change edited JSON") }
                            Text("Add the export you edited to detect removals and protect intervening local edits.")
                            TextButton(enabled = !vm.busy, onClick = { original.launch(arrayOf("*/*")) }) {
                                Text(
                                    if (review.original ==
                                        null
                                    ) {
                                        "Add original export"
                                    } else {
                                        "Original loaded · change file"
                                    },
                                )
                            }
                        }
                    })
                }
                DeftButton(
                    "Review ${vm.selected.size} selected changes",
                    { confirming = true },
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    enabled = !vm.busy && vm.selected.isNotEmpty(),
                )
            }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Apply selected changes?") },
            text = {
                Text(
                    vm.selected.groupingBy { it.group }.eachCount().entries.joinToString(
                        "\n",
                    ) { "${it.key} · ${it.value}" } +
                        if (vm.selected.any {
                                it.field == CATEGORY
                            }
                        ) {
                            "\nCategory edits can remove or reorder books. Metadata undo excludes categories."
                        } else {
                            ""
                        },
                )
            },
            confirmButton = {
                DeftButton("Apply changes", {
                    confirming = false
                    vm.apply()
                })
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Back to review") } },
        )
    }
}

@Composable
private fun RevisionRows(
    review: RevisionReview,
    selected: Set<RevisionChange>,
    choose: (Collection<RevisionChange>, Boolean) -> Unit,
    files: @Composable () -> Unit,
) {
    var openGroups by remember(review) { mutableStateOf(emptySet<String>()) }
    val groups = remember(review) { review.changes.groupBy { it.group } }
    LazyColumn(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { files() }
        item {
            Text(
                "Select the edits to apply. Category changes replace the listed fields.",
                style = DeftTypography.body,
            )
        }
        items(review.issues) { Text(it) }
        if (groups.isEmpty()) item { Text("No applicable differences.") }
        groups.forEach { (label, changes) ->
            item {
                ImportPanel {
                    val count = changes.count { it in selected }
                    val available = changes.count { !it.conflict }
                    Text(label.replaceFirstChar { it.uppercase() }, style = DeftTypography.title)
                    Text("$count of $available available changes selected")
                    if (label == CATEGORY) Text(remember(changes) { membershipImpact(changes) })
                    if (available > 0) ImportToggle("Select all available", count == available) { choose(changes, it) }
                    TextButton(onClick = {
                        openGroups =
                            if (label in openGroups) openGroups - label else openGroups + label
                    }) {
                        Text(if (label in openGroups) "Hide individual changes" else "Review individual changes")
                    }
                }
            }
            if (label in openGroups) {
                items(changes) { change ->
                    var expanded by remember(change) { mutableStateOf(false) }
                    if (change.conflict) {
                        Text("Local conflict · ${change.label}")
                    } else {
                        ImportToggle(change.label, change in selected) { choose(listOf(change), it) }
                    }
                    TextButton(
                        onClick = { expanded = !expanded },
                    ) { Text(if (expanded) "hide changes" else "show changes") }
                    if (expanded) Text(remember(change) { change.describe(review) })
                }
            }
        }
    }
}

@Suppress("CyclomaticComplexMethod") // Display each optional comparison field in order.
private fun RevisionChange.describe(review: RevisionReview): String {
    if (field !=
        CATEGORY
    ) {
        return listOfNotNull(
            original?.let {
                "Original export · ${it.displayValue()}"
            },
            "On this device · ${local.displayValue()}",
            "From edited file · ${incoming.displayValue()}",
        ).joinToString(
            "\n",
        )
    }
    val current = (local as? JsonObject).orEmpty()
    val desired = incoming.jsonObject
    return buildList {
        if (local == JsonNull) add("Create category")
        desired[TYPES]?.let { add("Types · ${current[TYPES] ?: "[]"} → $it") }
        desired[MEMBERS]?.let {
            val before = current[MEMBERS]?.jsonObject.orEmpty()
            val after = it.jsonObject
            for (hash in before.keys + after.keys) {
                if (before[hash] == after[hash]) continue
                val title =
                    review.edited.books[hash]?.get(TITLE) ?: review.original
                        ?.books
                        ?.get(hash)
                        ?.get(TITLE)
                add(
                    "${title?.jsonPrimitive?.content ?: hash} · " +
                        "${before[hash] ?: "absent"} → ${after[hash] ?: "removed"}",
                )
            }
        }
        if (conflict) add("Original · $original")
    }.joinToString("\n")
}

@Composable
private fun RevisionHistory(
    history: List<UndoPreview>,
    enabled: Boolean,
    revert: (Set<Long>) -> Unit,
) {
    var pending by remember(history) { mutableStateOf(emptyList<UndoPreview>()) }
    val batches =
        remember(history) {
            history
                .sortedByDescending { it.id }
                .groupBy { it.batch }
                .values
                .toList()
        }
    var expanded by remember { mutableStateOf<Pair<String, String>?>(null) }
    LazyColumn(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (history.isEmpty()) item { Text("No imported titles, author credits or editions to undo.") }
        batches.forEachIndexed { index, rows ->
            item {
                Text(
                    if (index ==
                        0
                    ) {
                        "Latest import"
                    } else {
                        "Earlier import ${batches.size - index}"
                    },
                    style = DeftTypography.title,
                )
                TextButton(
                    enabled = enabled,
                    onClick = { pending = rows },
                ) { Text("Undo all ${rows.size} edits in this import") }
            }
            rows.groupBy { it.group }.forEach { (group, changes) ->
                val key = rows.first().batch to group
                item {
                    DeftButton(
                        "${if (expanded == key) "Hide" else "Show"} $group (${changes.size})",
                        { expanded = if (expanded == key) null else key },
                        style = com.kmab.deft.core.designsystem.DeftButtonStyle.Secondary,
                    )
                }
                if (expanded == key) {
                    items(changes, key = { it.id }) { change ->
                        ImportPanel {
                            Text(change.book, style = DeftTypography.title)
                            UndoValues(change)
                            TextButton(
                                enabled = enabled,
                                onClick = { pending = listOf(change) },
                            ) { Text("Undo this change") }
                        }
                    }
                }
            }
        }
    }
    if (pending.isNotEmpty()) {
        val single = pending.singleOrNull()
        AlertDialog(
            onDismissRequest = { pending = emptyList() },
            title = { Text(single?.let { "Undo change to ${it.book}?" } ?: "Undo ${pending.size} metadata edits?") },
            text = {
                LazyColumn {
                    item {
                        if (single != null) {
                            UndoValues(single)
                        } else {
                            Text(
                                pending.groupingBy { it.group }.eachCount().entries.joinToString(
                                    "\n",
                                ) { "${it.key} · ${it.value}" },
                            )
                        }
                        Text("Later local edits will be kept.")
                    }
                }
            },
            confirmButton = {
                DeftButton("Confirm undo", {
                    revert(pending.map { it.id }.toSet())
                    pending = emptyList()
                }, enabled = enabled)
            },
            dismissButton = { TextButton(onClick = { pending = emptyList() }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun UndoValues(change: UndoPreview) {
    Text("Imported · ${change.imported}")
    Text("Restore · ${change.restore}")
}

private fun JsonElement.displayValue(): String =
    when (this) {
        JsonNull -> "None"
        is JsonPrimitive -> content
        is JsonArray -> joinToString { it.displayValue() }.ifEmpty { "None" }
        is JsonObject -> values.joinToString(" · ") { it.displayValue() }.ifEmpty { "None" }
    }
