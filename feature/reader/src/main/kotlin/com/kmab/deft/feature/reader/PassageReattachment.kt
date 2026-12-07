package com.kmab.deft.feature.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.database.entity.HighlightEntity
import com.kmab.deft.core.designsystem.DeftDialog
import com.kmab.deft.library.notes.NotesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.readium.r2.shared.publication.Locator

internal class PassageReattachment(
    private val scope: CoroutineScope,
    private val notes: NotesRepository,
    private val notice: (String) -> Unit,
) {
    val id = MutableStateFlow<Long?>(null)
    val selection = MutableStateFlow<Locator?>(null)

    fun restoreRequest(restored: String?) {
        val requested = restored?.let { runCatching { JSONObject(it).optLong("deftLocateHighlight") }.getOrNull() }
        if (requested != null && requested != 0L) begin(requested)
    }

    fun begin(highlightId: Long?) {
        selection.value = null
        id.value = highlightId
    }

    fun select(point: Locator): Boolean {
        if (id.value == null || point.text.highlight.isNullOrBlank()) return false
        selection.value = point
        return true
    }

    fun save(
        note: HighlightEntity,
        point: Locator,
    ) {
        if (note.id != id.value || selection.value != point) return
        val passage = point.text.highlight ?: return
        val metadata = point.locations.otherLocations + ("deftAnnotationId" to note.id)
        val locations = point.locations.copy(otherLocations = metadata)
        val replacement = point.copy(locations = locations)
        begin(null)
        scope.launch {
            try {
                val saved =
                    notes.relocateHighlight(
                        note.bookId,
                        note.id,
                        note.locator,
                        replacement.toJSON().toString(),
                        passage,
                        point.locations.totalProgression ?: note.totalProgression,
                    )
                notice(if (saved) "Passage located." else "The note changed. Open it again to locate the passage.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                notice("This passage could not be attached. Your note is still saved.")
            }
        }
    }
}

@Composable
internal fun ReattachmentPrompt(
    model: ReaderViewModel,
    rendered: Boolean,
    modifier: Modifier,
) {
    val action = model.reattachment
    val id by action.id.collectAsState()
    if (id == null || !rendered) return
    val annotations by model.annotations.state.collectAsState()
    val note = annotations.highlights.firstOrNull { it.id == id } ?: return
    val selection by action.selection.collectAsState()
    val replacement = selection
    if (replacement != null) {
        DeftDialog(
            "Attach this passage?",
            replacement.text.highlight.orEmpty(),
            "Attach",
            { action.save(note, replacement) },
            { action.selection.value = null },
        )
    } else {
        Surface(
            modifier.statusBarsPadding().padding(12.dp),
            shape = MaterialTheme.shapes.medium,
            shadowElevation = 2.dp,
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text("Locate passage", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Select the replacement text and choose Highlight or Note.",
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = { action.begin(null) }) { Text("Cancel") }
            }
        }
    }
}
