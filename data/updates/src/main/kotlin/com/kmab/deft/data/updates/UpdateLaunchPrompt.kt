package com.kmab.deft.data.updates

import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.hilt.navigation.compose.hiltViewModel
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftShapes
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors

/**
 * Placed once at the app root. Runs the automatic launch check and, when an update is found, tells the
 * reader, then shows the download and the install step. "later" hides it until the next launch.
 */
@Composable
fun UpdateLaunchPrompt() {
    val vm = hiltViewModel<UpdatesViewModel>()
    LaunchedEffect(vm) { vm.repository.checkAtLaunch() }
    val state by vm.repository.state.collectAsState()
    val visible by vm.repository.prompt.collectAsState()
    val actions = remember(vm) { vm.repository.actions() }
    if (visible && state.release() != null) UpdatePromptDialog(state, actions)
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun UpdatePromptDialog(
    state: UpdateState,
    actions: UpdateActions,
) {
    val colors = LocalDeftColors.current
    val busy = state is UpdateState.Downloading || state is UpdateState.Verifying
    Dialog(
        // Back hides the prompt, except mid-download, where only "cancel" should stop the work.
        onDismissRequest = { if (!busy) actions.later() },
        properties =
            DialogProperties(
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND) }
        Box(Modifier.fillMaxSize().background(colors.scrim).padding(24.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .clip(DeftShapes.card)
                    .background(colors.surface)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
                    .testTag("update-prompt"),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(promptTitle(state), style = DeftTypography.headline, color = colors.text)
                UpdateDetail(state, showNotes = false)
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    UpdatePromptButtons(state, actions)
                }
            }
        }
    }
}

@Composable
private fun UpdatePromptButtons(
    state: UpdateState,
    actions: UpdateActions,
) {
    when (state) {
        is UpdateState.Downloading, is UpdateState.Verifying ->
            DeftButton("cancel", actions.cancel, style = DeftButtonStyle.Text)
        is UpdateState.Installing -> DeftButton("close", actions.later, style = DeftButtonStyle.Text)
        else -> {
            DeftButton("later", actions.later, style = DeftButtonStyle.Text)
            when (state) {
                is UpdateState.Available -> DeftButton("update", actions.download)
                is UpdateState.Ready -> DeftButton("install", actions.install)
                else -> DeftButton("retry", actions.download)
            }
        }
    }
}

internal fun promptTitle(state: UpdateState): String =
    when (state) {
        is UpdateState.Downloading -> "downloading update"
        is UpdateState.Verifying -> "checking download"
        is UpdateState.Ready -> "ready to install"
        is UpdateState.Installing -> "installing update"
        is UpdateState.Failed -> "update failed"
        else -> "update available"
    }
