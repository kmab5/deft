package com.kmab.deft.data.exchange

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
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
import com.kmab.deft.core.database.entity.ImportUndoEntity
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftSettingsTopBar
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Composable
internal fun ProfileRevisionScreen(onBack: () -> Unit) {
    val vm = hiltViewModel<RevisionViewModel>()
    var history by remember { mutableStateOf(false) }
    val edited = rememberLauncherForActivityResult(OpenDocument()) { it?.let { uri -> vm.preview(uri, false) } }
    val original = rememberLauncherForActivityResult(OpenDocument()) { it?.let { uri -> vm.preview(uri, true) } }
    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { vm.loadHistory() }
    Column {
        DeftSettingsTopBar("review profile edits") {
            IconButton(onClick = onBack) { Icon(DeftActionIcons.Back, "back") }
        }
        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (vm.message.isNotEmpty()) Text(vm.message, Modifier.padding(12.dp))
        Row {
            TextButton(onClick = { history = !history }) { Text(if (history) "review edits" else "revert imports") }
        }
        if (history) {
            RevisionHistory(vm.history, !vm.busy, vm::revert)
        } else {
            val review = vm.review
            TextButton(
                enabled = !vm.busy,
                onClick = { edited.launch(arrayOf("*/*")) },
            ) { Text("choose edited profile") }
            if (review != null) {
                TextButton(enabled = !vm.busy, onClick = { original.launch(arrayOf("*/*")) }) {
                    Text(if (review.original == null) "compare with original export" else "change original export")
                }
                Column(Modifier.weight(1f)) { RevisionRows(review, vm.selected, vm::choose) }
                DeftButton(
                    "apply selected (${vm.selected.size})",
                    vm::apply,
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    enabled = !vm.busy && vm.selected.isNotEmpty(),
                )
            } else {
                Text(
                    "Choose the edited file first. Add its original export to identify removals and local conflicts.",
                    Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun RevisionRows(
    review: RevisionReview,
    selected: Set<RevisionChange>,
    choose: (Collection<RevisionChange>, Boolean) -> Unit,
) {
    var openGroups by remember(review) { mutableStateOf(emptySet<String>()) }
    val groups = remember(review) { review.changes.groupBy { it.group } }
    LazyColumn(Modifier.padding(horizontal = 16.dp)) {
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
                HorizontalDivider()
                if (label == CATEGORY) Text(remember(changes) { membershipImpact(changes) })
                TextButton(onClick = {
                    openGroups =
                        if (label in
                            openGroups
                        ) {
                            openGroups - label
                        } else {
                            openGroups + label
                        }
                }) {
                    Text(
                        "$label · ${changes.count { it in selected }}/${changes.size} selected",
                        style = DeftTypography.title,
                    )
                }
                Row {
                    TextButton(onClick = { choose(changes, true) }) { Text("select group") }
                    TextButton(onClick = { choose(changes, false) }) { Text("clear group") }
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
    if (field != CATEGORY) return "Original · ${original ?: "—"}\nLocal · $local\nIncoming · $incoming"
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
    history: List<ImportUndoEntity>,
    enabled: Boolean,
    revert: (Set<Long>) -> Unit,
) {
    LazyColumn(Modifier.padding(horizontal = 16.dp)) {
        if (history.isEmpty()) item { Text("No imported metadata to revert.") }
        history.groupBy { it.batch }.forEach { (batch, rows) ->
            item {
                HorizontalDivider()
                Text("Import ${batch.substringBefore('-')} · ${rows.size} changes", style = DeftTypography.title)
                TextButton(enabled = enabled, onClick = { revert(rows.map { it.id }.toSet()) }) { Text("revert batch") }
            }
            items(rows) { row ->
                TextButton(
                    enabled = enabled,
                    onClick = { revert(setOf(row.id)) },
                ) { Text("Revert ${row.field} · ${row.label}") }
            }
        }
    }
}
