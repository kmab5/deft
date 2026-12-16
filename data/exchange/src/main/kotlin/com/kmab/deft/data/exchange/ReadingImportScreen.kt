package com.kmab.deft.data.exchange

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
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
    var destination by androidx.compose.runtime.saveable
        .rememberSaveable { mutableStateOf("import") }
    if (destination != "import") {
        ProfileRevisionScreen(history = destination == "history") { destination = "import" }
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
        ImportNavigation(preview != null, vm.busy, onBack, vm::closePreview)
        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        vm.message?.let { Text(it, Modifier.padding(16.dp), color = LocalDeftColors.current.text) }
        if (preview == null) {
            SkippedNotice(null, "show skipped items", vm.skipped, Modifier.padding(horizontal = 4.dp))
            ImportOptions(!vm.busy, onEdit = { destination = "edit" }, onAdd = choose, onUndo = {
                destination =
                    "history"
            })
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
                        TextButton(
                            onClick = { vm.selectExact(true) },
                            enabled = !vm.busy,
                        ) { Text("Select exact matches") }
                        TextButton(onClick = { vm.selectExact(false) }, enabled = !vm.busy) { Text("Clear selection") }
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
                selectionLabel(vm.decisions.size, vm.standalone.size, fields),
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

@Composable
private fun ImportNavigation(
    previewing: Boolean,
    busy: Boolean,
    onBack: () -> Unit,
    closePreview: () -> Unit,
) {
    BackHandler(enabled = previewing) { closePreview() }
    val back = if (previewing) closePreview else onBack
    DeftSettingsTopBar(if (previewing) "Add reading data" else "Import reading data") {
        IconButton(onClick = back, enabled = !busy) { Icon(DeftActionIcons.Back, "Back") }
    }
}

private fun selectionLabel(
    books: Int,
    standalone: Int,
    fields: Set<ImportField>,
): String {
    val categories = if (ImportField.CATEGORIES in fields) standalone else 0
    return "Import " +
        listOfNotNull(
            counted(books, "book", "books").takeIf { books > 0 },
            counted(categories, "category", "categories").takeIf { categories > 0 },
        ).joinToString(" and ").ifEmpty { "selection" }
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
    TextButton(onClick = { expanded = !expanded }) { Text("Choose data types · ${fields.size} selected") }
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
internal fun ImportRowPanel(
    row: ImportRow,
    decision: ImportDecision?,
    target: ImportTarget?,
    onChoose: () -> Unit,
    onDecision: (ImportDecision?) -> Unit,
    enabled: Boolean,
) {
    val book = row.source
    var details by remember(row.source.hash, row.source.title) { mutableStateOf(false) }
    ImportPanel {
        val title = if (book.title == book.hash) target?.title ?: book.title else book.title
        Text(title, style = DeftTypography.title)
        if (book.authors.isNotEmpty()) Text(book.authors.joinToString(", "))
        Text(selectionSummary(row, decision, target))
        if (row.match == "Conflicting edition identifiers") Text(row.match)
        ProposedLinks(book, decision, onDecision)
        TextButton(onClick = {
            details = !details
        }) { Text(if (details) "Hide comparison" else "Compare data and conflict settings") }
        if (details) {
            BookMetadataComparison(book, target)
            Text(importDetails(book), style = DeftTypography.body)
            if (target != null) {
                Text(localDetails(target), style = DeftTypography.body)
                ImportToggle("Use file values when data conflicts", decision?.useIncoming == true) {
                    onDecision(decision?.copy(useIncoming = it))
                }
            }
        }
        if (row.canCreate && (decision == null || decision.id != null)) {
            TextButton(onClick = { onDecision(ImportDecision(null)) }, enabled = enabled) {
                Text("add as unavailable")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onChoose, enabled = enabled) {
                Text(if (target == null) "choose book" else "change book")
            }
            if (decision != null) TextButton(onClick = { onDecision(null) }, enabled = enabled) { Text("skip") }
        }
    }
}

private fun selectionSummary(
    row: ImportRow,
    decision: ImportDecision?,
    target: ImportTarget?,
): String {
    if (target == null) return matchSummary(row, decision, null)
    val reason = if (target in row.candidates) row.match else "manual match"
    return "Selected · ${target.title} · $reason"
}

@Composable
private fun ProposedLinks(
    book: ImportBook,
    decision: ImportDecision?,
    onDecision: (ImportDecision?) -> Unit,
) {
    book.credits.filter { it.identity != null }.distinct().forEach { credit ->
        val label = "Link ${credit.name} to ${credit.identity}"
        if (decision == null) {
            Text(label)
        } else {
            ImportToggle(label, credit in decision.confirmedLinks) {
                val links = decision.confirmedLinks
                onDecision(decision.copy(confirmedLinks = if (it) links + credit else links - credit))
            }
        }
    }
}

@Composable
private fun BookMetadataComparison(
    book: ImportBook,
    target: ImportTarget?,
) {
    book.identifiers.forEach { Text("${it.provider} · ${it.kind} · ${it.scope} · ${it.value}") }
    target?.edition?.let { Text("Local · Open Library edition · $it") }
    target?.isbns?.forEach { Text("Local · ISBN · $it") }
    target?.identifiers?.forEach { Text("Local · ${it.provider} · ${it.kind} · ${it.scope} · ${it.value}") }
    if (book.authorCreditsHidden) Text("File · Hide extracted author credits")
    if (target?.authorCreditsHidden == true) Text("Local · Extracted author credits hidden")
    book.credits.forEach { credit ->
        Text("${credit.role} · ${credit.name}")
        credit.platformNames.forEach { (catalog, name) -> Text("${credit.name} · $catalog · $name") }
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
    }.ifEmpty { listOf("no selected reading data") }.joinToString(" · ", prefix = "From file · ")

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
                        Column(Modifier.fillMaxWidth().clickable { onPick(book) }.padding(vertical = 10.dp)) {
                            Text(book.title, style = DeftTypography.title)
                            Text(
                                listOf(
                                    book.authors,
                                    book.format,
                                    book.hash.take(HASH_PREFIX),
                                ).filter(String::isNotBlank).joinToString(" · "),
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { DeftButton("close", onClose, style = DeftButtonStyle.Secondary) },
    )
}

@Composable
internal fun ImportPanel(content: @Composable () -> Unit) {
    val colors = LocalDeftColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface,
        contentColor = colors.text,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, colors.line),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
    }
}

@Composable
internal fun ImportOptions(
    enabled: Boolean,
    onEdit: () -> Unit,
    onAdd: () -> Unit,
    onUndo: () -> Unit,
) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ImportAction(
            "Apply an edited profile",
            "Apply categories, order, author credits and editions from your organized JSON.",
            DeftActionIcons.Match,
            enabled,
            onEdit,
        )
        ImportAction(
            "Add reading data",
            "Add history, ratings, notes or categories from JSON or CSV. Existing members stay in place.",
            DeftActionIcons.Folder,
            enabled,
            onAdd,
        )
        ImportAction(
            "Undo metadata edits",
            "Review imported titles, author credits and editions you can restore.",
            DeftActionIcons.History,
            enabled,
            onUndo,
        )
    }
}

@Composable
private fun ImportAction(
    title: String,
    description: String,
    icon: ImageVector,
    enabled: Boolean,
    open: () -> Unit,
) {
    val colors = LocalDeftColors.current
    Surface(
        onClick = open,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface,
        contentColor = colors.text,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, colors.line),
    ) {
        Row(
            Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = colors.accentText)
            Column(Modifier.weight(1f)) {
                Text(title, style = DeftTypography.title)
                Text(description, style = DeftTypography.body, color = colors.muted)
            }
            Icon(DeftActionIcons.ChevronRight, null)
        }
    }
}
