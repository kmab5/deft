package com.kmab.deft.feature.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftSheet
import com.kmab.deft.core.designsystem.DeftSwitch
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.FixedFit
import com.kmab.deft.core.model.FixedPreferences
import com.kmab.deft.format.fixed.OutlineEntry
import com.kmab.deft.format.fixed.PageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val MAX_OUTLINE_INDENT = 5

@Composable
private fun FixedSheetHeader(
    title: String,
    close: () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
        IconButton(onClick = close) { Icon(DeftActionIcons.Close, "Close $title") }
    }
}

@Composable
internal fun FixedPinnedNotesSheet(
    notes: List<FixedReaderEntry>,
    close: () -> Unit,
) {
    DeftSheet(close) {
        FixedSheetHeader(notes.firstOrNull()?.let { "Notes · file page ${it.page + 1}" } ?: "Notes", close)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(notes, key = { requireNotNull(it.noteId) }) { note -> Text(note.title) }
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    value: Boolean,
    change: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(value, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f))
        DeftSwitch(value, null)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FixedViewSheet(
    prefs: FixedPreferences,
    format: BookFormat,
    change: (FixedPreferences, Boolean) -> Unit,
    go: () -> Unit,
    zoom: (Float) -> Unit,
    close: () -> Unit,
) {
    DeftSheet(close) {
        FixedSheetHeader("View", close)
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Reading mode", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!prefs.continuous, { change(prefs.copy(continuous = false), false) }, { Text("Paged") })
                FilterChip(prefs.continuous, { change(prefs.copy(continuous = true), false) }, { Text("Continuous") })
            }
            Text("Fit", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FixedFit.entries.forEach { fit ->
                    FilterChip(prefs.fit == fit, {
                        change(prefs.copy(fit = fit), true)
                    }, { Text(fit.name.lowercase().replaceFirstChar { it.uppercase() }) })
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { zoom(1f / ACCESSIBLE_ZOOM_STEP) }) { Text("Zoom out") }
                TextButton(onClick = { zoom(ACCESSIBLE_ZOOM_STEP) }) { Text("Zoom in") }
            }
            HorizontalDivider()
            SwitchRow("Invert page colors", prefs.inverted) { change(prefs.copy(inverted = it), false) }
            if (format == BookFormat.CBZ) {
                SwitchRow("Right-to-left reading", prefs.rtl) { change(prefs.copy(rtl = it), false) }
            } else {
                SwitchRow("Crop page margins", prefs.crop) { change(prefs.copy(crop = it), false) }
            }
            TextButton(onClick = go) { Text("Go to page") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FixedContentsSheet(
    source: PageSource,
    entries: List<FixedReaderEntry>,
    page: Int,
    onJump: (FixedReaderEntry) -> Unit,
    onGo: () -> Unit,
    onAdd: () -> Unit,
    close: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf("Contents") }
    var outline by remember(source) { mutableStateOf<List<OutlineEntry>?>(null) }
    var outlineFailed by remember(source) { mutableStateOf(false) }
    LaunchedEffect(source) {
        val loaded = withContext(Dispatchers.IO) { source.safeOutline() }
        outlineFailed = loaded == null
        outline = loaded.orEmpty()
    }
    DeftSheet(close) {
        FixedSheetHeader("Navigate", close)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Contents", "Bookmarks", "Notes").forEach { name ->
                FilterChip(tab == name, { tab = name }, { Text(name) })
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onGo) { Text("Go to page") }
            TextButton(onClick = onAdd) { Text("Add note") }
        }
        val chapters = outline
        if (tab == "Contents") {
            when {
                chapters == null -> CircularProgressIndicator()
                outlineFailed -> Text("The table of contents could not be read.", Modifier.padding(vertical = 12.dp))
                chapters.isEmpty() ->
                    Text(
                        "This book has no table of contents.",
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                else -> {
                    val current = chapters.indexOfLast { it.page <= page }.coerceAtLeast(0)
                    val listState =
                        androidx.compose.foundation.lazy
                            .rememberLazyListState(current)
                    LazyColumn(state = listState) {
                        items(chapters) { chapter ->
                            val entry = FixedReaderEntry(chapter.title, chapter.page, false)
                            DestinationRow(entry, chapter.depth, onJump)
                        }
                    }
                }
            }
        } else {
            val list = entries.filter { it.bookmark == (tab == "Bookmarks") }
            if (list.isEmpty()) {
                Text(
                    if (tab ==
                        "Bookmarks"
                    ) {
                        "No bookmarks yet."
                    } else {
                        "No page notes yet."
                    },
                    Modifier.padding(vertical = 12.dp),
                )
            }
            LazyColumn {
                items(list) { DestinationRow(it, 0, onJump) }
            }
        }
    }
}

@Composable
private fun DestinationRow(
    entry: FixedReaderEntry,
    depth: Int,
    onJump: (FixedReaderEntry) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onJump(entry) }
            .padding(start = (depth.coerceIn(0, MAX_OUTLINE_INDENT) * 12).dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(entry.title, Modifier.weight(1f))
        Text(
            "p. ${entry.page + 1}",
            modifier = Modifier.padding(start = 8.dp),
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
internal fun FixedGoSheet(
    source: PageSource,
    jump: (Int) -> Unit,
    close: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var matches by remember { mutableStateOf(emptyList<Int>()) }
    val term = query.trim()
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(source, term) {
        matches = emptyList()
        searching = term.isNotEmpty()
        if (searching) {
            matches =
                withContext(Dispatchers.IO) {
                    (0 until source.pageCount).filter {
                        ensureActive()
                        source.safeLabel(it)?.equals(term, ignoreCase = true) == true
                    }
                }
            searching = false
        }
    }
    DeftSheet(close) {
        FixedSheetHeader("Go to page", close)
        OutlinedTextField(query, {
            query = it
        }, Modifier.fillMaxWidth(), label = { Text("Page label or file page") }, singleLine = true)
        val physical = term.toIntOrNull()?.takeIf { it in 1..source.pageCount }
        if (physical != null) {
            TextButton(onClick = { jump(physical - 1) }) { Text("File page $physical of ${source.pageCount}") }
        }
        if (searching) {
            CircularProgressIndicator(Modifier.padding(12.dp))
        } else if (matches.isEmpty() && term.isNotEmpty() && physical == null) {
            Text("No matching pages.", Modifier.padding(vertical = 12.dp))
        }
        LazyColumn {
            items(matches) { page ->
                TextButton(
                    onClick = { jump(page) },
                ) { Text("Page $term · file page ${page + 1} of ${source.pageCount}") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FixedNoteSheet(
    page: Int,
    pinned: Boolean,
    text: String,
    edit: (String) -> Unit,
    whole: () -> Unit,
    choose: () -> Unit,
    save: () -> Unit,
    close: () -> Unit,
) {
    DeftSheet(close) {
        FixedSheetHeader("Page note", close)
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("File page ${page + 1}", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!pinned, whole, { Text("Whole page") })
                FilterChip(pinned, choose, { Text(if (pinned) "Change spot" else "Choose a spot") })
            }
            OutlinedTextField(text, edit, Modifier.fillMaxWidth(), label = { Text("Note") }, minLines = 2, maxLines = 5)
        }
        FilledTonalButton(
            onClick = save,
            enabled = text.isNotBlank(),
            modifier = Modifier.align(Alignment.End).padding(top = 8.dp),
        ) {
            Text("Save note")
        }
    }
}
