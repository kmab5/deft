package com.kmab.deft.data.backup

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftDialog
import com.kmab.deft.core.designsystem.DeftSwitch
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

internal const val FOLDER_PROMPT = "restore-folder-prompt"

internal fun pendingFolderPrompt(context: Context): Int =
    File(context.filesDir, FOLDER_PROMPT).takeIf { it.isFile }?.readText()?.toIntOrNull() ?: 0

internal fun dismissFolderPrompt(context: Context) {
    File(context.filesDir, FOLDER_PROMPT).delete()
}

@Composable
fun RestoreFolderPrompt(onReconnect: () -> Unit) {
    val context = LocalContext.current
    var count by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(context) { count = withContext(Dispatchers.IO) { pendingFolderPrompt(context) } }
    if (count > 0) {
        val dismiss: (Boolean) -> Unit = { reconnect ->
            count = 0
            scope.launch {
                withContext(Dispatchers.IO) { dismissFolderPrompt(context) }
                if (reconnect) onReconnect()
            }
        }
        DeftDialog(
            title = "library restored",
            body =
                "Give Deft access to ${folderCount(count)} to open your books. " +
                    "You can also reconnect them later in Library settings.",
            confirmLabel = "reconnect",
            dismissLabel = "later",
            onConfirm = { dismiss(true) },
            onDismiss = { dismiss(false) },
        )
    }
}

@Composable
fun RestoreFoldersEntry(onOpen: () -> Unit) {
    val vm = hiltViewModel<BackupViewModel>()
    LaunchedEffect(vm) { vm.refresh() }
    if (vm.folders.isNotEmpty()) {
        BackupPanel {
            BackupLink(
                "reconnect restored folders",
                "${folderCount(vm.folders.size)} awaiting access on this device.",
                DeftActionIcons.FolderPlus,
                onOpen,
            )
        }
    }
}

private fun folderCount(count: Int) = if (count == 1) "1 book folder" else "$count book folders"

@Composable
internal fun RestoreGrants(
    vm: BackupViewModel,
    onBack: () -> Unit,
) {
    if (vm.folders.isEmpty()) return
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val grant =
        rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
            vm.folders.find { it.uri == selected }?.let { folder -> if (uri != null) vm.grant(folder, uri) }
        }
    BackupPanel {
        BackupHeading("reconnect book folders", DeftActionIcons.FolderPlus)
        BackupDetail(
            "Choose each original folder or its new location. Scanning reconnects your books to their history.",
        )
        vm.folders.forEach { folder ->
            HorizontalDivider(color = LocalDeftColors.current.line)
            BackupLink(folder.name, folder.displayPath, DeftActionIcons.Folder) {
                selected = folder.uri
                grant.launch(Uri.parse(folder.uri))
            }
        }
        DeftButton("do this later", onBack, style = DeftButtonStyle.Text)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ConfirmRestore(
    vm: BackupViewModel,
    preview: RestorePreview,
) {
    var safety by rememberSaveable(preview.stage.name) { mutableStateOf(true) }
    val save = rememberLauncherForActivityResult(CreateDocument("application/zip")) { it?.let(vm::restore) }
    BackupPanel {
        BackupHeading("replace library?", DeftActionIcons.History)
        BackupDetail("The backup will replace your books, notes, history and settings on this device.")
        HorizontalDivider(color = LocalDeftColors.current.line)
        LibrarySnapshot("on this device", preview.currentDate, preview.currentCount)
        HorizontalDivider(color = LocalDeftColors.current.line)
        LibrarySnapshot("from backup", preview.info.created, preview.info.books)
    }
    BackupPanel {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(safety, role = Role.Switch) { safety = it },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("save a safety backup", style = DeftTypography.label)
                BackupDetail(
                    if (safety) {
                        "Choose where to keep a copy of the current library."
                    } else {
                        "Your current library will be replaced without a copy."
                    },
                )
            }
            DeftSwitch(safety, onCheckedChange = null)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeftButton(
                if (safety) "save & restore" else "replace library",
                { if (safety) save.launch("deft-safety-backup-${LocalDate.now()}.zip") else vm.restore(null) },
                icon = DeftActionIcons.History,
            )
            DeftButton("cancel", vm::cancelPreview, style = DeftButtonStyle.Text)
        }
    }
}

@Composable
private fun LibrarySnapshot(
    label: String,
    instant: Instant,
    count: Int,
) {
    val date =
        DateTimeFormatter
            .ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withZone(ZoneId.systemDefault())
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = DeftTypography.label)
            BackupDetail(date.format(instant))
        }
        Text(if (count == 1) "1 book" else "$count books", style = DeftTypography.mono)
    }
}
