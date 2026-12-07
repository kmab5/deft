package com.kmab.deft.feature.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.kmab.deft.core.model.FixedPreferences
import com.kmab.deft.core.model.ReaderPreferences
import com.kmab.deft.feature.readersettings.PlaybackIntervalSlider
import kotlinx.coroutines.delay

internal data class FixedPlaybackSettings(
    val global: ReaderPreferences = ReaderPreferences(),
    val tracking: ReaderTrackingState = ReaderTrackingState(),
    val saveSeconds: (Int) -> Unit = {},
) {
    val allowed: Boolean get() = !tracking.idle && !(tracking.active && !tracking.keepAwake)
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
    var previous = withFrameNanos { it }
    do {
        val advanced =
            if (!camera.prefs.continuous && !camera.canSweep()) {
                delay(seconds * MILLIS_PER_SECOND)
                previous = withFrameNanos { it }
                advanceAutomatically(0f)
            } else {
                val frame = withFrameNanos { it }
                val fraction = (frame - previous).coerceIn(0L, MAX_FRAME_NANOS) / NANOS_PER_SECOND.toDouble()
                previous = frame
                val distance = (camera.scrollSpan * fraction / seconds).toFloat()
                val sweep = (width * fraction / camera.prefs.sweepSeconds).toFloat()
                advanceAutomatically(distance, sweep, seconds)
            }
    } while (advanced)
}

@Composable
internal fun FixedPlaybackControl(
    ui: FixedReaderUi,
    settings: FixedPlaybackSettings,
    change: (FixedPreferences, Boolean) -> Unit,
) {
    val available = playbackAvailable(ui, settings)
    val active = ui.playbackSeconds != null
    val previousSeconds = ui.lastPlaybackSeconds
    val showControl = available && (settings.global.autoScrollEnabled || previousSeconds != null)
    ReaderPlaybackButton(showControl, ui.chrome, ui.prefs.continuous || ui.view?.camera?.canSweep() == true, active) {
        when {
            active -> ui.playbackSeconds = null
            previousSeconds != null -> {
                ui.playbackSeconds = previousSeconds
                ui.chrome = false
            }
            else -> ui.choosingSpeed = true
        }
    }
    if (ui.choosingSpeed) {
        FixedPlaybackSheet(
            settings.global.autoScrollSeconds,
            ui.prefs,
            { ui.choosingSpeed = false },
        ) { seconds, prefs ->
            change(prefs, false)
            settings.saveSeconds(seconds)
            ui.lastPlaybackSeconds = seconds
            ui.playbackSeconds = seconds
            ui.choosingSpeed = false
            ui.chrome = false
        }
    }
}

@Composable
private fun FixedPlaybackSheet(
    initialSeconds: Int,
    prefs: FixedPreferences,
    close: () -> Unit,
    start: (Int, FixedPreferences) -> Unit,
) {
    var seconds by rememberSaveable { mutableIntStateOf(initialSeconds) }
    var sweepSeconds by rememberSaveable { mutableIntStateOf(prefs.sweepSeconds) }
    var sweep by rememberSaveable { androidx.compose.runtime.mutableStateOf(prefs.lineSweep) }
    val continuous = prefs.continuous || sweep
    DeftSheet(close) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val title = if (continuous) "Auto-scroll" else "Automatic page turns"
            Text(title, style = MaterialTheme.typography.headlineSmall)
            if (sweep) Text("Vertical advance", style = MaterialTheme.typography.labelMedium)
            PlaybackIntervalSlider(continuous, seconds) { seconds = it }
            SwitchRow("Sweep zoomed rows", sweep) { sweep = it }
            if (sweep) {
                Text(
                    "Zoom until the page is wider than the screen to sweep each row.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text("Horizontal sweep", style = MaterialTheme.typography.labelMedium)
                PlaybackIntervalSlider(true, sweepSeconds) { sweepSeconds = it }
            }
            Button(onClick = {
                start(seconds, prefs.copy(lineSweep = sweep, sweepSeconds = sweepSeconds))
            }, modifier = Modifier.fillMaxWidth()) {
                Text(if (continuous) "Start scrolling" else "Start turning pages")
            }
        }
    }
}

private const val MILLIS_PER_SECOND = 1_000L
private const val NANOS_PER_SECOND = 1_000_000_000L
private const val MAX_FRAME_NANOS = 100_000_000L
