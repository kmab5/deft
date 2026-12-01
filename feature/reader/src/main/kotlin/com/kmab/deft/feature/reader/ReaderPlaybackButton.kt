package com.kmab.deft.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import kotlinx.coroutines.delay

@Composable
internal fun ReaderPlaybackButton(
    available: Boolean,
    chrome: Boolean,
    scroll: Boolean,
    active: Boolean,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val timeout = readerControlTimeoutMillis()
    val reading = available && active && !chrome && !focused
    var hidden by remember(reading, timeout) { mutableStateOf(false) }
    LaunchedEffect(reading, timeout) {
        if (reading) {
            delay(timeout)
            hidden = true
        }
    }

    val systemBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val clearance by animateDpAsState(if (chrome) 6.dp else systemBottom + 32.dp, label = "reader controls clearance")
    val label = if (scroll) "auto-scroll" else "automatic page turns"
    AnimatedVisibility(available && !hidden, enter = fadeIn(), exit = fadeOut()) {
        SmallFloatingActionButton(
            onClick = onClick,
            interactionSource = interaction,
            modifier =
                Modifier
                    .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
                    .padding(end = 14.dp, bottom = clearance),
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Icon(
                if (active) DeftActionIcons.Paused else DeftActionIcons.Play,
                if (active) "Pause $label" else "Start $label",
            )
        }
    }
}

@Composable
internal fun readerControlTimeoutMillis(): Long =
    LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        originalTimeoutMillis = CONTROL_TIMEOUT_MILLIS,
        containsIcons = true,
        containsText = true,
        containsControls = true,
    ) ?: CONTROL_TIMEOUT_MILLIS

private const val CONTROL_TIMEOUT_MILLIS = 4_000L
