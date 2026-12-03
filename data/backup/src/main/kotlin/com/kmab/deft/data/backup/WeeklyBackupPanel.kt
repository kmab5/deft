package com.kmab.deft.data.backup

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftSwitch
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons

@Composable
internal fun WeeklyPanel(vm: BackupViewModel) {
    val options = vm.options
    val destination = options.folder
    val folder =
        rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
            if (uri != null) vm.configure(uri, options.keep)
        }
    BackupPanel {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(destination != null, role = Role.Switch) { enabled ->
                    if (enabled) folder.launch(null) else vm.configure(null, options.keep)
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BackupHeading("weekly backup", DeftActionIcons.Calendar)
                BackupDetail(
                    if (destination == null) {
                        "Choose a folder to start a weekly schedule."
                    } else {
                        "A new backup is saved every week."
                    },
                )
            }
            DeftSwitch(destination != null, onCheckedChange = null)
        }
        if (destination != null) {
            HorizontalDivider(color = LocalDeftColors.current.line)
            BackupLink(
                "backup folder",
                DocumentsContract.getTreeDocumentId(destination),
                DeftActionIcons.Folder,
                { folder.launch(destination) },
            )
            HorizontalDivider(color = LocalDeftColors.current.line)
            RetentionSetting(options.keep, destination, vm::configure)
        }
        options.error?.let { Text(it, style = DeftTypography.body, color = LocalDeftColors.current.error) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RetentionSetting(
    keep: Int,
    folder: Uri,
    onConfigure: (Uri, Int) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var draft by rememberSaveable(keep) { mutableStateOf(keep.toString()) }
    if (editing) {
        val count = draft.toIntOrNull()?.takeIf { it > 0 }
        OutlinedTextField(
            value = draft,
            onValueChange = { if (it.all(Char::isDigit)) draft = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("backups to keep") },
            isError = count == null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeftButton("save", {
                if (count != null) {
                    editing = false
                    onConfigure(folder, count)
                }
            }, enabled = count != null)
            DeftButton("cancel", { editing = false }, style = DeftButtonStyle.Text)
        }
    } else {
        BackupLink(
            "retention",
            if (keep == 1) "Keep the latest backup." else "Keep the latest $keep backups.",
            DeftActionIcons.History,
        ) {
            draft = keep.toString()
            editing = true
        }
    }
}
