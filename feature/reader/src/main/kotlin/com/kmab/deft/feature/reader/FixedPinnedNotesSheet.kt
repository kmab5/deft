package com.kmab.deft.feature.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftSheet
import com.kmab.deft.core.model.HighlightColor
import com.kmab.deft.feature.notes.HighlightColorChoices

@Composable
internal fun FixedPinnedNotesSheet(
    notes: List<FixedReaderEntry>,
    update: (Long, HighlightColor, String?) -> Unit,
    close: () -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    var text by rememberSaveable { mutableStateOf("") }
    var color by rememberSaveable { mutableStateOf(HighlightColor.PURPLE) }
    val selected = notes.firstOrNull { it.noteId == editing }
    DeftSheet(close) {
        if (selected != null) {
            FixedSheetHeader("Edit page note", close)
            PinEditor(text, { text = it }, color, { color = it }, cancel = { editing = null }) {
                update(requireNotNull(selected.noteId), color, text)
                editing = null
            }
        } else {
            FixedSheetHeader(notes.firstOrNull()?.let { "Notes · file page ${it.page + 1}" } ?: "Notes", close)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(notes, key = { requireNotNull(it.noteId) }) { note ->
                    val id = requireNotNull(note.noteId)
                    Column {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(note.title, Modifier.weight(1f))
                            TextButton(onClick = {
                                text = note.title
                                color = note.color
                                editing = id
                            }) { Text("Edit") }
                        }
                        HighlightColorChoices(note.color, { update(id, it, null) }, pin = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun PinEditor(
    text: String,
    changeText: (String) -> Unit,
    color: HighlightColor,
    changeColor: (HighlightColor) -> Unit,
    cancel: () -> Unit,
    save: () -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            text,
            changeText,
            Modifier.fillMaxWidth(),
            label = { Text("Note") },
            minLines = 2,
            maxLines = 5,
        )
        HighlightColorChoices(color, changeColor, pin = true)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = cancel) { Text("Cancel") }
            FilledTonalButton(onClick = save, enabled = text.isNotBlank()) { Text("Save note") }
        }
    }
}
