package com.kmab.deft.data.backup

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Process
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftSettingsTopBar
import com.kmab.deft.core.designsystem.DeftShapes
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.LocalDeftNoticeState
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import java.time.LocalDate

@Composable
fun BackupScreen(
    onBack: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    val vm = hiltViewModel<BackupViewModel>()
    val context = LocalContext.current
    val operation = vm.operation
    BackupNotices(vm)
    val save = rememberLauncherForActivityResult(CreateDocument("application/zip")) { it?.let(vm::save) }
    val open = rememberLauncherForActivityResult(OpenDocument()) { it?.let(vm::inspect) }
    LaunchedEffect(vm) { vm.refresh() }
    val back = {
        when {
            vm.finished -> closeApp(context)
            vm.preview != null -> vm.cancelPreview()
            else -> onBack()
        }
    }
    BackHandler(enabled = operation != null || vm.finished || vm.preview != null) { if (operation == null) back() }
    Column {
        DeftSettingsTopBar(if (vm.preview != null) "restore backup" else "backup & export") {
            IconButton(onClick = back, enabled = operation == null) { Icon(DeftActionIcons.Back, "back") }
        }
        val contentScroll = key(vm.preview?.stage?.name, vm.finished) { rememberScrollState() }
        Column(
            Modifier.verticalScroll(contentScroll).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val preview = vm.preview
            when {
                operation != null -> BackupProgress(operation)
                vm.finished ->
                    BackupPanel {
                        BackupHeading("restore ready", DeftActionIcons.Check)
                        BackupDetail("Close and reopen Deft to load your restored library.")
                        DeftButton("close Deft", { closeApp(context) })
                    }
                preview != null -> ConfirmRestore(vm, preview)
                else -> {
                    RestoreGrants(vm, onBack)
                    LocalBackupPanel(
                        onCreate = { save.launch("deft-backup-${LocalDate.now()}.zip") },
                        onRestore = {
                            open.launch(
                                arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed"),
                            )
                        },
                    )
                    WeeklyPanel(vm)
                    BackupPanel {
                        BackupLink(
                            "import reading data",
                            "Review reading history and match it to your library.",
                            DeftActionIcons.History,
                            onImport,
                        )
                        BackupLink(
                            "export CSV or Reading Profile",
                            "Share books, ratings and reading history.",
                            DeftActionIcons.Share,
                            onExport,
                        )
                    }
                }
            }
            if (LocalDeftNoticeState.current == null) vm.message?.let { BackupDetail(it) }
        }
    }
}

@Composable
private fun BackupNotices(vm: BackupViewModel) {
    val notices = LocalDeftNoticeState.current ?: return
    LaunchedEffect(vm.message, notices) {
        vm.message?.let {
            notices.show(it, vm.messageKind)
            vm.dismissMessage()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalBackupPanel(
    onCreate: () -> Unit,
    onRestore: () -> Unit,
) {
    BackupPanel {
        BackupHeading("local backup", DeftActionIcons.Backup)
        BackupDetail("Save your library, notes, settings and custom assets in a ZIP. Book files stay in their folders.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeftButton("create backup", onCreate, icon = DeftActionIcons.Added)
            DeftButton("restore", onRestore, style = DeftButtonStyle.Secondary, icon = DeftActionIcons.History)
        }
    }
}

@Composable
private fun BackupProgress(operation: BackupOperation) {
    BackupPanel {
        BackupHeading(operation.title, DeftActionIcons.Backup)
        BackupDetail(operation.detail)
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            color = LocalDeftColors.current.accentText,
            trackColor = LocalDeftColors.current.surface2,
        )
    }
}

@Composable
internal fun BackupPanel(content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalDeftColors.current
    Surface(
        Modifier.fillMaxWidth(),
        shape = DeftShapes.card,
        color = colors.surface,
        contentColor = colors.text,
        border = BorderStroke(1.dp, colors.line),
    ) {
        Column(
            Modifier.animateContentSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

@Composable
internal fun BackupHeading(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.size(22.dp), tint = LocalDeftColors.current.accentText)
        Text(title, style = DeftTypography.title)
    }
}

@Composable
internal fun BackupDetail(detail: String) {
    Text(detail, style = DeftTypography.body, color = LocalDeftColors.current.muted)
}

@Composable
internal fun BackupLink(
    title: String,
    detail: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = LocalDeftColors.current.accentText)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = DeftTypography.label)
            BackupDetail(detail)
        }
        Icon(DeftActionIcons.ChevronRight, null, tint = LocalDeftColors.current.muted)
    }
}

private fun closeApp(context: Context) {
    generateSequence(context) {
        (it as? ContextWrapper)?.baseContext
    }.filterIsInstance<Activity>().firstOrNull()?.finishAndRemoveTask()
    Process.killProcess(Process.myPid())
}
