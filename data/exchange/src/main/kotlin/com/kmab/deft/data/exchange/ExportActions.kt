package com.kmab.deft.data.exchange

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftNoticeKind
import com.kmab.deft.core.designsystem.LocalDeftNoticeState
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun ExportActions(
    snapshot: ExportSnapshot,
    csv: Boolean,
    unmatched: Boolean,
    privacy: ExportPrivacy,
    enabled: Boolean,
) {
    val context = LocalContext.current
    val notices = LocalDeftNoticeState.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var pendingFile by rememberSaveable { mutableStateOf<String?>(null) }
    val save =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val file = pendingFile?.let(::File)
            val target = result.data?.data
            pendingFile = null
            if (file != null) {
                scope.launch {
                    busy = true
                    try {
                        if (result.resultCode == Activity.RESULT_OK && target != null) {
                            withContext(Dispatchers.IO) { ExportFile.save(context, file, target) }
                            notices?.show("Export saved", DeftNoticeKind.Success)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        notices?.show(
                            "Couldn’t save the export. Choose a location and try again.",
                            DeftNoticeKind.Error,
                        )
                    } finally {
                        file.delete()
                        busy = false
                    }
                }
            }
        }

    fun export(toFile: Boolean) {
        busy = true
        scope.launch {
            try {
                val prepared = withContext(Dispatchers.IO) { snapshot.prepareFile(context, csv, unmatched, privacy) }
                if (toFile) {
                    pendingFile = prepared.file.absolutePath
                    save.launch(
                        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = prepared.mime
                            putExtra(Intent.EXTRA_TITLE, prepared.file.name)
                        },
                    )
                } else {
                    context.startActivity(prepared.chooser(context))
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
    val ready = enabled && !busy && pendingFile == null
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DeftButton("save file", { export(true) }, enabled = ready, icon = DeftActionIcons.Folder)
        DeftButton(
            "share",
            { export(false) },
            style = DeftButtonStyle.Secondary,
            enabled = ready,
            icon = DeftActionIcons.Share,
        )
    }
}
