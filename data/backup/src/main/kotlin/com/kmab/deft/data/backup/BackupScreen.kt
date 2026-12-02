package com.kmab.deft.data.backup

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Process
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kmab.deft.core.designsystem.DeftSettingsTopBar
import com.kmab.deft.core.designsystem.DeftShapes
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.LocalDeftNoticeState
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun RestoreFoldersEntry(onOpen: () -> Unit) {
    val vm = hiltViewModel<BackupViewModel>()
    LaunchedEffect(Unit) { vm.refresh() }
    if (vm.folders.isNotEmpty()) {
        OutlinedButton(onOpen) { Text("restore library folders (${vm.folders.size})") }
    }
}

@Composable
fun BackupScreen(
    onBack: () -> Unit,
    onExport: () -> Unit,
) {
    val vm = hiltViewModel<BackupViewModel>()
    val context = LocalContext.current
    val notices = LocalDeftNoticeState.current
    LaunchedEffect(vm.message) {
        vm.message?.let {
            if (notices != null) {
                notices.show(it, vm.messageKind)
                vm.dismissMessage()
            }
        }
    }
    val save = rememberLauncherForActivityResult(CreateDocument("application/zip")) { it?.let(vm::save) }
    val open = rememberLauncherForActivityResult(OpenDocument()) { it?.let(vm::inspect) }
    LaunchedEffect(Unit) { vm.refresh() }
    BackHandler(enabled = vm.busy || vm.finished) { if (vm.finished) closeApp(context) }
    Column {
        DeftSettingsTopBar("backup & export") {
            IconButton(onClick = { if (vm.finished) closeApp(context) else onBack() }, enabled = !vm.busy) {
                Icon(DeftActionIcons.Back, "back")
            }
        }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when {
                vm.busy -> CircularProgressIndicator()
                vm.finished ->
                    BackupPanel("restore ready") {
                        Text(
                            "Reopen Deft to use your restored library. Reconnect folders in Library settings.",
                        )
                        Button(onClick = { closeApp(context) }) { Text("close Deft") }
                    }
                vm.preview != null -> ConfirmRestore(vm, requireNotNull(vm.preview))
                else -> {
                    RestoreGrants(vm, onBack)
                    BackupPanel("local backup") {
                        Text(
                            "Save your history, notes, settings, covers and fonts. Book files stay in their folders.",
                        )
                        Button(
                            onClick = { save.launch("deft-backup-${LocalDate.now()}.zip") },
                        ) { Text("create backup") }
                        OutlinedButton(onClick = {
                            open.launch(
                                arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed"),
                            )
                        }) {
                            Text("restore from backup")
                        }
                    }
                    WeeklyPanel(vm)
                    BackupPanel("export") {
                        OutlinedButton(onExport) { Text("export CSV or Reading Profile") }
                    }
                }
            }
            if (notices == null) vm.message?.let { Text(it, style = DeftTypography.body) }
        }
    }
}

@Composable
private fun ConfirmRestore(
    vm: BackupViewModel,
    preview: RestorePreview,
) {
    var safety by rememberSaveable(preview.stage.name) { mutableStateOf(true) }
    val save = rememberLauncherForActivityResult(CreateDocument("application/zip")) { it?.let(vm::restore) }
    val date = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())
    BackupPanel("replace library?") {
        Text("backup • ${date.format(preview.info.created)} • ${preview.info.books} books")
        Text("current library • ${date.format(preview.currentDate)} • ${preview.currentCount} books")
        Row(
            Modifier.toggleable(safety, role = Role.Checkbox) { safety = it },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(safety, onCheckedChange = null)
            Text("save a safety backup before replacing my library")
        }
        Button(onClick = {
            if (safety) save.launch("deft-safety-backup-${LocalDate.now()}.zip") else vm.restore(null)
        }) { Text(if (safety) "save backup and restore" else "replace without safety backup") }
        TextButton(vm::cancelPreview) { Text("cancel") }
    }
}

@Composable
private fun RestoreGrants(
    vm: BackupViewModel,
    onBack: () -> Unit,
) {
    if (vm.folders.isEmpty()) return
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val grant =
        rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
            vm.folders.find { it.uri == selected }?.let { folder -> if (uri != null) vm.grant(folder, uri) }
        }
    BackupPanel("reconnect library folders") {
        Text("Choose the original folder or its new location. Scanning reconnects each book with its history.")
        vm.folders.forEach { folder ->
            OutlinedButton(onClick = {
                selected = folder.uri
                grant.launch(null)
            }) { Text(folder.displayPath) }
        }
        TextButton(onBack) { Text("do this later") }
    }
}

@Composable
private fun WeeklyPanel(vm: BackupViewModel) {
    val options = vm.options
    var keep by remember(options.keep) { mutableStateOf(options.keep.toString()) }
    val count = keep.toIntOrNull()?.takeIf { it > 0 }
    val folder =
        rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
            if (uri != null && count != null) vm.configure(uri, count)
        }
    BackupPanel("weekly backup") {
        Text(if (options.folder == null) "off" else "on • ${options.folder.lastPathSegment.orEmpty()}")
        Text("A restore brings back the retention count. Active weekly schedules keep their folder and count.")
        OutlinedTextField(keep, { keep = it }, label = { Text("number of backups to keep") }, singleLine = true)
        OutlinedButton(onClick = { folder.launch(null) }, enabled = count != null) { Text("choose backup folder") }
        options.folder?.let {
            if (count != null && count != options.keep) {
                TextButton(onClick = { vm.configure(it, count) }) { Text("save retention") }
            }
            TextButton(onClick = { vm.configure(null, options.keep) }) { Text("turn off weekly backup") }
        }
        options.error?.let { Text(it) }
    }
}

@Composable
private fun BackupPanel(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalDeftColors.current
    Surface(
        Modifier.fillMaxWidth(),
        shape = DeftShapes.card,
        color = colors.surface,
        contentColor = colors.text,
        border = BorderStroke(1.dp, colors.line),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = DeftTypography.title)
            content()
        }
    }
}

private fun closeApp(context: Context) {
    generateSequence(context) {
        (it as? ContextWrapper)?.baseContext
    }.filterIsInstance<Activity>().firstOrNull()?.finishAndRemoveTask()
    Process.killProcess(Process.myPid())
}
