package com.kmab.deft.data.exchange

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftSettingsTopBar
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons

@Composable
fun ReadingImportScreen(onBack: () -> Unit) {
    var revision by androidx.compose.runtime.saveable
        .rememberSaveable { mutableStateOf(false) }
    if (revision) {
        ProfileRevisionScreen { revision = false }
        return
    }
    val vm = hiltViewModel<ReadingImportViewModel>()
    val picker = rememberLauncherForActivityResult(OpenDocument()) { it?.let(vm::chooseFile) }
    val choose = { picker.launch(arrayOf("*/*")) }
    val preview = vm.preview
    var fields by remember(preview) { mutableStateOf(ImportField.entries.toSet()) }
    var fileOrder by remember(preview) { mutableStateOf(false) }
    var picking by remember(preview) { mutableIntStateOf(-1) }
    val byId = remember(preview) { preview?.library.orEmpty().associateBy { it.id } }
    val duplicate = remember(preview, vm.decisions) { preview?.duplicateTargets(vm.decisions) == true }
    Column {
        DeftSettingsTopBar("import reading data") {
            IconButton(onClick = onBack) { Icon(DeftActionIcons.Back, "back") }
        }
        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        vm.message?.let { Text(it, Modifier.padding(16.dp), color = LocalDeftColors.current.text) }
        if (preview == null) {
            SkippedNotice(null, "show skipped items", vm.skipped, Modifier.padding(horizontal = 4.dp))
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Choose a full or partial profile JSON, or a Goodreads, StoryGraph or Hardcover CSV.",
                )
                Text("Match entries to books in your library and review changes before importing.")
                DeftButton("choose file", choose, enabled = !vm.busy)
                TextButton(
                    onClick = { revision = true },
                    enabled = !vm.busy,
                ) { Text("compare, replace or revert profile edits") }
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Text("${preview.file.format} · ${preview.rows.size} entries", style = DeftTypography.title)
                    Text(
                        "Choose books to import. Deft keeps local values when records disagree.",
                    )
                    ImportFieldsPanel(
                        fields,
                        { fields = it },
                        fileOrder,
                        { fileOrder = it },
                    )
                    preview.file.notices.forEach { Text(it, style = DeftTypography.body) }
                    val unread = preview.file.skipped
                    SkippedNotice(
                        "${counted(unread.size, "entry", "entries")} could not be read and will be left out.",
                        "show unreadable entries",
                        unread,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { vm.selectExact(true) }, enabled = !vm.busy) { Text("select exact") }
                        TextButton(onClick = { vm.selectExact(false) }, enabled = !vm.busy) { Text("skip all") }
                    }
                    TextButton(onClick = choose, enabled = !vm.busy) { Text("choose another file") }
                }
                if (ImportField.CATEGORIES in fields) {
                    items(preview.file.emptyCategories.toList()) { name ->
                        ImportToggle("category · $name", name in vm.standalone) { vm.selectCategory(name, it) }
                    }
                }
                itemsIndexed(preview.rows) { index, row ->
                    val decision = vm.decisions[index]
                    ImportRowPanel(
                        row.copy(source = row.source.selected(fields)),
                        decision,
                        decision?.let { byId[it.id] },
                        onChoose = { picking = index },
                        onDecision = { vm.select(index, it) },
                        enabled = !vm.busy,
                    )
                }
            }
            if (duplicate) {
                Text("Two entries point to the same local book. Skip or rematch one.", Modifier.padding(16.dp))
            }
            DeftButton(
                "import selected",
                { vm.apply(fields, fileOrder) },
                modifier = Modifier.padding(16.dp).fillMaxWidth(),
                enabled = !duplicate && !vm.busy && hasSelection(fields, vm.decisions, vm.standalone),
            )
        }
    }
    if (preview != null && picking in preview.rows.indices) {
        ImportTargetPicker(preview, picking, onClose = { picking = -1 }) { book ->
            vm.select(picking, ImportDecision(book.id))
            picking = -1
        }
    }
}

private fun hasSelection(
    fields: Set<ImportField>,
    decisions: Map<Int, ImportDecision>,
    standalone: Set<String>,
): Boolean {
    val includeEmpty = ImportField.CATEGORIES in fields && standalone.isNotEmpty()
    return fields.isNotEmpty() && (decisions.isNotEmpty() || includeEmpty)
}

@Composable
private fun ImportFieldsPanel(
    fields: Set<ImportField>,
    select: (Set<ImportField>) -> Unit,
    fileOrder: Boolean,
    setFileOrder: (Boolean) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) { Text("data to import (${fields.size})") }
    if (expanded) {
        ImportField.entries.forEach { field ->
            ImportToggle(field.label, field in fields) { select(if (it) fields + field else fields - field) }
        }
        if (ImportField.CATEGORIES in fields) {
            ImportToggle("use file order for existing members", fileOrder, setFileOrder)
        }
    }
}

@Composable
internal fun ImportToggle(
    label: String,
    checked: Boolean,
    change: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, null, Modifier.padding(8.dp))
        Text(label)
    }
}

/** Says how many rows, entries or category memberships were left out and lists each with its reason on request. */
@Composable
private fun SkippedNotice(
    summary: String?,
    action: String,
    issues: List<ImportIssue>,
    modifier: Modifier = Modifier,
) {
    if (issues.isEmpty()) return
    var listing by remember(issues) { mutableStateOf(false) }
    Column(modifier) {
        if (summary != null) Text(summary)
        TextButton(onClick = { listing = true }) { Text(action) }
    }
    if (listing) {
        AlertDialog(
            onDismissRequest = { listing = false },
            title = { Text(action.removePrefix("show ")) },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(issues) { issue ->
                        Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
                            Text(issue.label)
                            Text(issue.reason, style = DeftTypography.body)
                        }
                    }
                }
            },
            confirmButton = { DeftButton("close", { listing = false }, style = DeftButtonStyle.Secondary) },
        )
    }
}

@Composable
private fun ImportRowPanel(
    row: ImportRow,
    decision: ImportDecision?,
    target: ImportTarget?,
    onChoose: () -> Unit,
    onDecision: (ImportDecision?) -> Unit,
    enabled: Boolean,
) {
    val book = row.source
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider()
        val title = if (book.title == book.hash) target?.title ?: book.title else book.title
        Text(title, style = DeftTypography.title)
        if (book.authors.isNotEmpty()) Text(book.authors.joinToString(", "))
        Text(matchSummary(row, decision, target))
        Text(importDetails(book), style = DeftTypography.body)
        if (target != null) {
            Text(if (target in row.candidates) row.match else "Manually selected book")
            Text(localDetails(target), style = DeftTypography.body)
            TextButton(
                onClick = { onDecision(decision?.copy(useIncoming = !decision.useIncoming)) },
                enabled = enabled,
            ) {
                Text(
                    if (decision?.useIncoming ==
                        true
                    ) {
                        "Use incoming values on conflict ✓"
                    } else {
                        "Keep local values on conflict ✓"
                    },
                )
            }
        }
        if (row.canCreate && (decision == null || decision.id != null)) {
            TextButton(onClick = { onDecision(ImportDecision(null)) }, enabled = enabled) {
                Text("add as unavailable")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onChoose, enabled = enabled) {
                Text(
                    if (target ==
                        null
                    ) {
                        "choose book"
                    } else {
                        "change book"
                    },
                )
            }
            if (decision != null) TextButton(onClick = { onDecision(null) }, enabled = enabled) { Text("skip") }
        }
    }
}

private fun matchSummary(
    row: ImportRow,
    decision: ImportDecision?,
    target: ImportTarget?,
): String =
    when {
        decision != null && decision.id == null -> "Add as unavailable. Scanning this file will relink it."
        target != null -> "Import into ${target.label}"
        row.canCreate && row.candidates.isEmpty() -> "No local copy. Add this book to keep its reading data."
        row.source.hash == null && row.candidates.size != 1 ->
            "Scan the book first, or choose its local edition. This CSV has no file hash."
        row.candidates.isEmpty() -> "No matching local book. This entry will be skipped."
        else -> "${row.candidates.size} local suggestion(s). Choose a book to include this entry."
    }

private fun importDetails(book: ImportBook): String =
    buildList {
        book.rating?.let { add("$it stars") }
        book.favorite?.let { add(if (it) "favorite" else "not a favorite") }
        book.review?.let { add("review “$it”") }
        book.state?.let { add(it.name.lowercase().replace('_', ' ')) }
        if (book.annotations.isNotEmpty()) add("${book.annotations.size} anchored annotations")
        if (book.attempts.isNotEmpty()) add("${book.attempts.size} dated read-through(s)")
        if (book.categories.isNotEmpty()) {
            add(book.categories.entries.joinToString { (name, order) -> order?.let { "$name (#$it)" } ?: name })
        }
    }.joinToString(" · ", prefix = "Incoming · ")

private fun localDetails(target: ImportTarget): String =
    buildList {
        target.rating?.let { add("$it stars") }
        if (target.favorite) add("favorite")
        target.review?.let { add("review “$it”") }
        target.reads.maxByOrNull { it.id }?.let {
            add(
                it.outcome.name
                    .lowercase()
                    .replace('_', ' '),
            )
        }
    }.ifEmpty { listOf("no reading data") }.joinToString(" · ", prefix = "Local · ")

@Composable
private fun ImportTargetPicker(
    preview: ImportPreview,
    index: Int,
    onClose: () -> Unit,
    onPick: (ImportTarget) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val row = preview.rows[index]
    val results =
        remember(query, row) {
            val suggested = row.candidates.map { it.id }.toSet()
            (
                row.candidates +
                    preview.library.filterNot {
                        it.id in suggested
                    }
            ).filter { it.label.contains(query, ignoreCase = true) }
        }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("match ${row.source.title}") },
        text = {
            Column {
                OutlinedTextField(query, { query = it }, singleLine = true, label = { Text("Search your library") })
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(results, key = { it.id }) { book ->
                        TextButton(onClick = { onPick(book) }) { Text(book.label) }
                    }
                }
            }
        },
        confirmButton = { DeftButton("close", onClose, style = DeftButtonStyle.Secondary) },
    )
}
