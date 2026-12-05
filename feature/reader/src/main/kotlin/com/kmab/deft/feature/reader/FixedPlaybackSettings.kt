package com.kmab.deft.feature.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kmab.deft.core.designsystem.DeftSheet
import com.kmab.deft.core.model.ReaderPreferences
import kotlinx.coroutines.delay

internal data class FixedPlaybackSettings(
    val global: ReaderPreferences = ReaderPreferences(),
    val tracking: ReaderTrackingState = ReaderTrackingState(),
    val saveSeconds: (Int) -> Unit = {},
) {
    val allowed: Boolean get() = global.autoScrollEnabled && !tracking.idle && !(tracking.active && !tracking.keepAwake)
}

@Composable
internal fun FixedPlaybackEffects(
    ui: FixedReaderUi,
    settings: FixedPlaybackSettings,
) {
    ObservePlaybackLifecycle(ui)
    LaunchedEffect(settings.allowed, ui.failed, settings.tracking.finishPrompt) {
        if (!settings.allowed || ui.failed || settings.tracking.finishPrompt) ui.playbackSeconds = null
    }
    val canvas = ui.view
    val seconds = ui.playbackSeconds
    val reading = playbackAvailable(ui, settings) && !ui.chrome && !ui.touching
    LaunchedEffect(canvas, reading, seconds, ui.prefs.continuous, ui.activityTick) {
        if (reading && seconds != null && canvas != null) {
            canvas.playAtInterval(seconds)
            ui.playbackSeconds = null
        }
    }
}

@Composable
private fun ObservePlaybackLifecycle(ui: FixedReaderUi) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, ui) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE) {
                    ui.playbackSeconds = null
                    ui.touching = false
                }
            }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}

@Composable
private fun playbackAvailable(
    ui: FixedReaderUi,
    settings: FixedPlaybackSettings,
): Boolean {
    val active = settings.allowed && !settings.tracking.finishPrompt && ui.ready
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val resumed = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val foreground = resumed && LocalWindowInfo.current.isWindowFocused
    return active && foreground && !ui.overlayOpen
}

internal suspend fun FixedPageCanvas.playAtInterval(seconds: Int) {
    // A finger-up may have launched a fling or a committed page turn. Let it settle first.
    while (manualMotionInProgress) withFrameNanos { }
    if (!camera.prefs.continuous) {
        do {
            delay(seconds * MILLIS_PER_SECOND)
        } while (advanceAutomatically(0f))
        return
    }
    var previous = withFrameNanos { it }
    do {
        val elapsed =
            withFrameNanos { frame ->
                (frame - previous).coerceIn(0L, MAX_FRAME_NANOS).also { previous = frame }
            }
        val distance = (height * (elapsed.toDouble() / NANOS_PER_SECOND) / seconds).toFloat()
    } while (advanceAutomatically(distance))
}

@Composable
internal fun FixedPlaybackControl(
    ui: FixedReaderUi,
    settings: FixedPlaybackSettings,
) {
    val available = playbackAvailable(ui, settings)
    ReaderPlaybackButton(available, ui.chrome, ui.prefs.continuous, ui.playbackSeconds != null) {
        if (ui.playbackSeconds != null) ui.playbackSeconds = null else ui.choosingSpeed = true
    }
    if (ui.choosingSpeed) {
        FixedPlaybackSheet(settings.global.autoScrollSeconds, ui.prefs.continuous, { ui.choosingSpeed = false }) {
            settings.saveSeconds(it)
            ui.playbackSeconds = it
            ui.choosingSpeed = false
            ui.chrome = false
        }
    }
}

@Composable
private fun FixedPlaybackSheet(
    initialSeconds: Int,
    continuous: Boolean,
    close: () -> Unit,
    start: (Int) -> Unit,
) {
    var seconds by rememberSaveable { mutableIntStateOf(initialSeconds) }
    DeftSheet(close) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val title = if (continuous) "Auto-scroll" else "Automatic page turns"
            Text(title, style = MaterialTheme.typography.headlineSmall)
            PlaybackIntervalSlider(continuous, seconds) { seconds = it }
            Button(onClick = { start(seconds) }, modifier = Modifier.fillMaxWidth()) {
                Text(if (continuous) "Start scrolling" else "Start turning pages")
            }
        }
    }
}

private const val MILLIS_PER_SECOND = 1_000L
private const val NANOS_PER_SECOND = 1_000_000_000L
private const val MAX_FRAME_NANOS = 100_000_000L
