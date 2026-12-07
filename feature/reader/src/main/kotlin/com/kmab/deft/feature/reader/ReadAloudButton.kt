package com.kmab.deft.feature.reader

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.kmab.deft.core.designsystem.icons.DeftActionIcons

@Composable
internal fun ReadAloudButton(
    playing: Boolean,
    onClick: () -> Unit,
) {
    FilledTonalButton(onClick, Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
        Icon(if (playing) DeftActionIcons.Paused else DeftActionIcons.Play, null)
        Spacer(Modifier.width(6.dp))
        Text(if (playing) "Pause read-aloud" else "Read aloud")
    }
}

@Composable
internal fun rememberReadAloud(
    activity: ReaderActivity,
    session: ReaderSession?,
    notice: (String) -> Unit,
    listening: (Long, Boolean) -> Unit,
): ReadAloud? {
    val scope = rememberCoroutineScope()
    val speech =
        remember(session) {
            session?.takeIf { it.reflowable }?.let { book ->
                ReadAloud(activity, scope, book.opened.publication, notice) { listening(book.bookId, it) }
            }
        }
    DisposableEffect(activity, speech) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) speech?.pause() }
        activity.lifecycle.addObserver(observer)
        onDispose {
            activity.lifecycle.removeObserver(observer)
            speech?.reset()
        }
    }
    return speech
}

@Composable
internal fun SpeechControls(
    speech: ReadAloud?,
    chrome: Boolean,
    state: ReaderState,
    navigator: ReaderNavigator,
) {
    if (speech == null || !state.rendered) return
    if (chrome || speech.playing) {
        ReadAloudButton(speech.playing) {
            if (speech.playing) {
                speech.pause()
            } else {
                navigator.playback.stop()
                speech.play(state.locator, navigator::followSpeech)
            }
        }
    }
}

@Composable
internal fun SpeechInterruptionEffect(
    speech: ReadAloud?,
    navigating: Boolean,
    idle: Boolean,
) {
    LaunchedEffect(speech, navigating, idle) {
        if (navigating) speech?.reset()
        if (idle) speech?.pause()
    }
}
