package com.kmab.deft.feature.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kmab.deft.core.database.model.BookDetails
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftSheet
import com.kmab.deft.core.designsystem.DeftSwitch
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.model.TxtOptions
import kotlinx.coroutines.launch
import java.nio.charset.Charset

@Composable
internal fun TxtPreparationPanel(details: BookDetails) {
    var open by rememberSaveable(details.book.id) { mutableStateOf(false) }
    DeftButton("text options", { open = true }, style = DeftButtonStyle.Secondary)
    if (open) TxtPreparationSheet(details, { open = false })
}

@Composable
private fun TxtPreparationSheet(
    details: BookDetails,
    close: () -> Unit,
    model: TxtPreparationViewModel = hiltViewModel(),
) {
    val saved = remember(details.book.readerPrefsJson) { TxtOptions.fromJson(details.book.readerPrefsJson) }
    var encoding by rememberSaveable { mutableStateOf(saved.encoding) }
    var join by rememberSaveable { mutableStateOf(saved.joinWrappedLines) }
    val options = TxtOptions(encoding, join)
    var preview by remember(options) { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(details.files, options) {
        preview = model.preview(details, options) ?: "Preview unavailable. Check access to the book’s folder."
    }
    DeftSheet({ if (!saving) close() }) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("text options", style = DeftTypography.headline)
            TextEncodingPicker(encoding, { encoding = it })
            Row(
                Modifier.fillMaxWidth().toggleable(value = join, role = Role.Switch) { join = it },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("join wrapped lines", Modifier.weight(1f), style = DeftTypography.body)
                DeftSwitch(join, null)
            }
            Text("preview", style = DeftTypography.label, color = LocalDeftColors.current.muted)
            Text(
                preview ?: "Loading preview…",
                style = DeftTypography.body,
                maxLines = PREVIEW_LINES,
                overflow = TextOverflow.Ellipsis,
            )
            if (error) Text("Couldn’t save text options. Try again.", style = DeftTypography.body)
            DeftButton("save", {
                saving = true
                scope.launch {
                    try {
                        model.save(details.book.id, options)
                        close()
                    } catch (_: android.database.sqlite.SQLiteException) {
                        error = true
                    } finally {
                        saving = false
                    }
                }
            }, enabled = !saving && options != saved)
        }
    }
}

@Composable
private fun TextEncodingPicker(
    value: String?,
    select: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val encodings = remember { listOf(null) + TxtOptions.encodings.filter(Charset::isSupported) }
    Box {
        DeftButton("encoding · ${value ?: "automatic"}", { expanded = true }, style = DeftButtonStyle.Secondary)
        DropdownMenu(expanded, { expanded = false }, containerColor = LocalDeftColors.current.surface) {
            encodings.forEach { encoding ->
                DropdownMenuItem(
                    text = { Text(encoding ?: "automatic") },
                    onClick = {
                        expanded = false
                        select(encoding)
                    },
                )
            }
        }
    }
}

private const val PREVIEW_LINES = 7
