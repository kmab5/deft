package com.kmab.deft.data.exchange

import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftNoticeKind
import com.kmab.deft.core.designsystem.DeftNoticeState
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.LocalDeftNoticeState
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun ExportActions(
    snapshot: ExportSnapshot?,
    format: ExportFormat,
    unmatched: Boolean,
    privacy: ExportPrivacy,
    count: Int,
    onLock: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val notices = LocalDeftNoticeState.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var pendingFile by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(busy, pendingFile) { onLock(busy || pendingFile != null) }
    val save =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val file = pendingFile?.let(::File)
            val target = result.data?.data?.takeIf { result.resultCode == Activity.RESULT_OK }
            pendingFile = null
            if (file != null) {
                busy = true
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        finishExportSave(context, file, target, notices)
                    } finally {
                        busy = false
                    }
                }
            }
        }

    if (snapshot == null) return

    val latestPreparation by rememberUpdatedState { snapshot.prepareFile(context, format, unmatched, privacy) }

    fun export(toFile: Boolean) {
        val preparation = latestPreparation
        busy = true
        scope.launch {
            try {
                deliverExport(
                    prepare = preparation,
                ) { prepared ->
                    if (toFile) {
                        pendingFile = prepared.file.absolutePath
                        save.launch(prepared.createDocument())
                    } else {
                        context.startActivity(prepared.chooser(context))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                pendingFile = null
                notices?.show("Couldn’t prepare this export. Try again.", DeftNoticeKind.Error)
            } finally {
                busy = false
            }
        }
    }
    val ready = count > 0 && !busy && pendingFile == null
    val privateCounts = profilePreview(format, snapshot, privacy)
    ExportFooter(count, privateCounts, busy, ready) { toFile -> export(toFile) }
}

internal suspend fun finishExportSave(
    context: Context,
    file: File,
    target: Uri?,
    notices: DeftNoticeState?,
) {
    try {
        if (target != null) {
            withContext(Dispatchers.IO) { ExportFile.save(context, file, target) }
            notices?.show("Export saved", DeftNoticeKind.Success)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        notices?.show("Couldn’t save the export. Choose a location and try again.", DeftNoticeKind.Error)
    } finally {
        discardExportFile(file)
    }
}

private fun profilePreview(
    format: ExportFormat,
    snapshot: ExportSnapshot,
    privacy: ExportPrivacy,
): String? {
    if (format != ExportFormat.Profile) return null
    val notes = if (privacy.notes) snapshot.noteCount else 0
    val quotes = if (privacy.quotes) snapshot.quoteCount else 0
    return "$notes notes · $quotes quotes"
}

@Composable
private fun ExportFooter(
    count: Int,
    privateCounts: String?,
    busy: Boolean,
    ready: Boolean,
    export: (Boolean) -> Unit,
) {
    val colors = LocalDeftColors.current
    Surface(color = colors.surface, border = BorderStroke(1.dp, colors.line)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.accent)
            Text(
                if (busy) "Preparing your file…" else "$count ${if (count == 1) "book" else "books"} to export",
                style = DeftTypography.label,
                color = colors.text,
            )
            privateCounts?.let { Text(it, style = DeftTypography.mono, color = colors.muted) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DeftButton(
                    "save file",
                    { export(true) },
                    Modifier.weight(1f),
                    enabled = ready,
                    icon = DeftActionIcons.Folder,
                )
                DeftButton(
                    "share",
                    { export(false) },
                    Modifier.weight(1f),
                    style = DeftButtonStyle.Secondary,
                    enabled = ready,
                    icon = DeftActionIcons.Share,
                )
            }
        }
    }
}
