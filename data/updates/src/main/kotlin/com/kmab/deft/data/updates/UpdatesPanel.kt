package com.kmab.deft.data.updates

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftShapes
import com.kmab.deft.core.designsystem.DeftSwitch
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import java.util.Locale

private const val BYTES_PER_MB = 1024.0 * 1024.0

/** What the reader can do about an update, wherever it is shown. */
internal class UpdateActions(
    val check: () -> Unit,
    val download: () -> Unit,
    val cancel: () -> Unit,
    val install: () -> Unit,
    val later: () -> Unit,
)

internal fun UpdateRepository.actions() = UpdateActions(::check, ::download, ::cancel, ::install, ::later)

/**
 * The "updates" section shown inside the About screen: the installed version, the launch-check switch,
 * a "check for updates" button and the current state of the update.
 */
@Composable
fun UpdatesPanel(modifier: Modifier = Modifier) {
    val vm = hiltViewModel<UpdatesViewModel>()
    val state by vm.repository.state.collectAsState()
    val atLaunch by vm.checkAtLaunch.collectAsState(initial = true)
    val context = LocalContext.current
    val version =
        remember(context) {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unavailable"
        }
    val actions = remember(vm) { vm.repository.actions() }
    UpdatesPanelContent(state, version, atLaunch, vm::setCheckAtLaunch, actions, modifier)
}

@Composable
internal fun UpdatesPanelContent(
    state: UpdateState,
    installedVersion: String,
    checkAtLaunch: Boolean,
    onCheckAtLaunch: (Boolean) -> Unit,
    actions: UpdateActions,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDeftColors.current
    Surface(
        modifier = modifier.fillMaxWidth().animateContentSize().testTag("updates-panel"),
        shape = DeftShapes.card,
        color = colors.surface,
        contentColor = colors.text,
        border = BorderStroke(1.dp, colors.line),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("updates", style = DeftTypography.title)
                Text("installed version $installedVersion", style = DeftTypography.mono, color = colors.muted)
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(checkAtLaunch, role = Role.Switch, onValueChange = onCheckAtLaunch),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("check at launch", style = DeftTypography.label)
                    Text(
                        "Ask GitHub for a newer release when Deft opens. Nothing about your library is sent, " +
                            "and nothing downloads until you choose to.",
                        style = DeftTypography.body,
                        color = colors.muted,
                    )
                }
                DeftSwitch(checkAtLaunch, onCheckedChange = null)
            }
            HorizontalDivider(color = colors.line)
            UpdateDetail(state, showNotes = true)
            UpdatePanelButtons(state, actions)
        }
    }
}

/** The words and progress for a state. The panel and the launch prompt add their own buttons. */
@Composable
internal fun UpdateDetail(
    state: UpdateState,
    showNotes: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDeftColors.current
    Column(
        modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state is UpdateState.Checking || state is UpdateState.Verifying) {
            LinearProgressIndicator(
                Modifier.fillMaxWidth().testTag("update-progress"),
                color = colors.accent,
                trackColor = colors.surface2,
            )
        }
        if (state is UpdateState.Downloading) {
            LinearProgressIndicator(
                progress = { downloadFraction(state.received, state.release.asset.size) },
                modifier = Modifier.fillMaxWidth().testTag("update-progress"),
                color = colors.accent,
                trackColor = colors.surface2,
            )
        }
        updateSummary(state)?.let {
            Text(
                it,
                Modifier.testTag("update-status"),
                style = DeftTypography.body,
                color = if (state is UpdateState.Failed) colors.error else colors.text,
            )
        }
        val notes = (state as? UpdateState.Available)?.release?.notes
        if (showNotes && !notes.isNullOrEmpty()) {
            Text("release notes", style = DeftTypography.label)
            Text(notes, Modifier.testTag("update-notes"), style = DeftTypography.body, color = colors.muted)
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun UpdatePanelButtons(
    state: UpdateState,
    actions: UpdateActions,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (state) {
            UpdateState.Idle, UpdateState.UpToDate ->
                DeftButton("check for updates", actions.check, style = DeftButtonStyle.Secondary)
            UpdateState.Checking -> Unit
            is UpdateState.Available -> {
                DeftButton("download", actions.download)
                DeftButton("check again", actions.check, style = DeftButtonStyle.Text)
            }
            is UpdateState.Downloading, is UpdateState.Verifying ->
                DeftButton("cancel", actions.cancel, style = DeftButtonStyle.Secondary)
            is UpdateState.Ready -> DeftButton("install", actions.install)
            is UpdateState.Installing -> DeftButton("check again", actions.check, style = DeftButtonStyle.Text)
            is UpdateState.Failed ->
                DeftButton(
                    "retry",
                    if (state.release == null) actions.check else actions.download,
                    style = DeftButtonStyle.Secondary,
                )
        }
    }
}

internal fun updateSummary(state: UpdateState): String? =
    when (state) {
        UpdateState.Idle -> null
        UpdateState.Checking -> "Checking GitHub…"
        UpdateState.UpToDate -> "You're up to date."
        is UpdateState.Available ->
            "Deft ${state.release.version.name} is available. The download is ${megabytes(state.release.asset.size)}."
        is UpdateState.Downloading ->
            "Downloaded ${megabytes(state.received)} of ${megabytes(state.release.asset.size)}."
        is UpdateState.Verifying -> "Checking the download…"
        is UpdateState.Ready -> "Deft ${state.release.version.name} is ready to install."
        is UpdateState.Installing -> "Android will ask you to confirm the install."
        is UpdateState.Failed -> state.message
    }

internal fun downloadFraction(
    received: Long,
    size: Long,
): Float = if (size <= 0) 0f else (received.toFloat() / size).coerceIn(0f, 1f)

internal fun megabytes(bytes: Long): String = String.format(Locale.getDefault(), "%.1f MB", bytes / BYTES_PER_MB)
