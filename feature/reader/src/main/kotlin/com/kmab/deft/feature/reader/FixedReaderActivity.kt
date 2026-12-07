package com.kmab.deft.feature.reader

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.PowerManager
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.kmab.deft.core.datastore.ReaderSettingsRepository
import com.kmab.deft.core.designsystem.DeftNoticeHost
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.rememberDeftNoticeState
import com.kmab.deft.core.model.HighlightColor
import com.kmab.deft.core.model.ReaderPreferences
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import javax.inject.Inject

private const val DARK_BACKGROUND_THRESHOLD = 0.5f

@AndroidEntryPoint
internal class FixedReaderActivity : ComponentActivity() {
    @Inject lateinit var settings: ReaderSettingsRepository

    @Inject lateinit var launcher: ReaderLauncher
    private val document: FixedDocumentModel by viewModels()
    private val model: FixedReaderViewModel by viewModels()
    private lateinit var readerWindow: ReaderWindow
    private val volumeKeys = ReaderVolumeKeys()
    private var foreground = false
    private var overlay = false
    private var volumeEnabled = false
    private val turns = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    private val screenOff =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context?,
                intent: Intent?,
            ) = model.visible(false)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readerWindow = ReaderWindow(window)
        ContextCompat.registerReceiver(
            this,
            screenOff,
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        setContent {
            val prefs by settings.preferences.collectAsStateWithLifecycle(ReaderPreferences())
            val themes by settings.customThemes.collectAsStateWithLifecycle(emptyList())
            ReaderTheme(prefs.activeTheme(isSystemInDarkTheme(), themes)) { Content(prefs) }
        }
    }

    @Composable
    private fun Content(global: ReaderPreferences) {
        val opened by document.state.collectAsStateWithLifecycle()
        val state = model.state.collectAsStateWithLifecycle().value
        val tracking = model.trackingState.collectAsStateWithLifecycle().value
        val dark = LocalDeftColors.current.bg.luminance() < DARK_BACKGROUND_THRESHOLD
        val onChromeChanged = rememberFixedReaderChrome(global.fullScreen, dark, readerWindow::showChrome)
        val notices = rememberDeftNoticeState()
        LaunchedEffect(model) { model.notices.collect { notices.show(it) } }
        LaunchedEffect(state.completed) { if (state.completed) finish() }
        SideEffect { applyWindow(global, state, tracking) }
        Surface(modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when (val active = opened) {
                    FixedOpen.Loading -> CircularProgressIndicator()
                    is FixedOpen.Password -> DocumentPassword(active.rejected, document::open, ::finish)
                    is FixedOpen.Failed ->
                        AlertDialog(
                            onDismissRequest = ::finish,
                            title = { Text("Couldn’t open book") },
                            text = { Text(active.message) },
                            confirmButton = { TextButton(onClick = { document.open(null) }) { Text("Retry") } },
                            dismissButton = { TextButton(onClick = ::finish) { Text("Back") } },
                        )
                    is FixedOpen.Open -> OpenBook(active, state, tracking, global, onChromeChanged)
                }
                DeftNoticeHost(notices, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
            }
        }
    }

    @Composable
    private fun OpenBook(
        active: FixedOpen.Open,
        state: FixedReaderState,
        tracking: ReaderTrackingState,
        global: ReaderPreferences,
        onChromeChanged: (Boolean) -> Unit,
    ) {
        val jump = remember(active) { document.launchLocator }
        var attempt by remember(active) { mutableIntStateOf(0) }
        var error by remember(active) { mutableStateOf(false) }
        LaunchedEffect(active, attempt) {
            error = false
            try {
                model.prepare(document.bookId, active.source.pageCount, active.source.rightToLeft, jump)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: IllegalStateException) {
                error = true
            } catch (_: IllegalArgumentException) {
                error = true
            } catch (_: android.database.sqlite.SQLiteException) {
                error = true
            } catch (_: java.io.IOException) {
                error = true
            }
        }
        // A peeked note stays the launch target across restoration until the reader reads on from it.
        LaunchedEffect(state.ready, state.peeking) {
            if (state.ready && !state.peeking) document.markJumpHandled()
        }
        if (error) {
            AlertDialog(
                onDismissRequest = ::finish,
                title = { Text("Couldn’t start reading") },
                text = { Text("Check the book is in your library and your device has free space.") },
                confirmButton = { TextButton(onClick = { attempt++ }) { Text("Retry") } },
                dismissButton = { TextButton(onClick = ::finish) { Text("Back") } },
            )
            return
        }
        if (state.ready && state.openingChoice == null) {
            FixedReaderViewer(
                source = active.source,
                format = active.format,
                title = active.title,
                initialPosition = state.position,
                initialPreferences = state.prefs,
                entries = remember(state.bookmarks, state.notes) { state.entries() },
                onPosition = model::moved,
                onPreferences = model::preferences,
                onInteraction = model::interaction,
                onBack = ::finish,
                onBookmark = model::toggleBookmark,
                onAddNote = model::addNote,
                onUpdatePin = model::updatePin,
                onChromeChanged = onChromeChanged,
                onOverlayChanged = {
                    overlay = it
                    syncVisibility()
                },
                turns = turns,
                edgeTaps = global.tapToTurn,
                playback =
                    FixedPlaybackSettings(global, tracking) { seconds ->
                        lifecycleScope.launch { settings.update { it.copy(autoScrollSeconds = seconds) } }
                    },
                initialPin = remember(jump) { jump?.let { noteEntry("", it) } },
                returnTo = state.returnTo,
            )
        }
        ReaderIdleOverlay(tracking.idle && state.ready && !tracking.finishPrompt, model::resume)
        ReaderTrackingDialogs(
            state.openingChoice,
            tracking.finishPrompt,
            state.choosing,
            model::choose,
            ::finish,
            model::finish,
            model::declineFinish,
        )
    }

    private fun applyWindow(
        global: ReaderPreferences,
        state: FixedReaderState,
        tracking: ReaderTrackingState,
    ) {
        volumeEnabled = global.volumeKeys && state.ready && state.openingChoice == null && !tracking.finishPrompt
        readerWindow.apply(
            global.copy(
                keepScreenOn =
                    global.keepScreenOn && tracking.keepAwake && state.ready && !tracking.finishPrompt,
            ),
        )
        applyReaderOrientation(global.orientation)
    }

    override fun onKeyDown(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean = handleVolume(event) || super.onKeyDown(keyCode, event)

    override fun onKeyUp(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean = handleVolume(event) || super.onKeyUp(keyCode, event)

    private fun handleVolume(event: KeyEvent): Boolean =
        volumeKeys.handle(event, volumeEnabled && !overlay) { turns.tryEmit(if (it) 1 else -1) }

    private fun syncVisibility() =
        model.visible(foreground && !overlay && getSystemService(PowerManager::class.java).isInteractive)

    override fun onResume() {
        super.onResume()
        foreground = true
        syncVisibility()
    }

    override fun onPause() {
        foreground = false
        model.visible(false)
        readerWindow.restore()
        volumeKeys.reset()
        super.onPause()
    }

    override fun finish() {
        if (!isFinishing) {
            model.visible(false)
            val saved = launcher.onClosing(document.bookId, model.state.value.completed)
            model.afterPendingTracking { runOnUiThread { saved() } }
        }
        super.finish()
    }

    override fun onDestroy() {
        readerWindow.release()
        unregisterReceiver(screenOff)
        super.onDestroy()
    }
}

@Composable
internal fun rememberFixedReaderChrome(
    fullScreen: Boolean,
    dark: Boolean,
    showChrome: (Boolean, Boolean, Boolean) -> Unit,
): (Boolean) -> Unit {
    // Read visibility during composition so a toolbar tap alone schedules the window update.
    val (visible, setVisible) = remember { mutableStateOf(true) }
    SideEffect { showChrome(visible, fullScreen, dark) }
    return setVisible
}

private fun FixedReaderState.entries(): List<FixedReaderEntry> =
    bookmarks.mapNotNull { bookmark ->
        FixedLocator.position(bookmark.locator)?.let { FixedReaderEntry(bookmark.label, it.page, true) }
    } +
        notes.mapNotNull { note ->
            noteEntry(note.note ?: note.text, note.locator)?.copy(
                noteId = note.id,
                color =
                    note.color ?: HighlightColor.NONE,
            )
        }

private fun noteEntry(
    title: String,
    locator: String,
): FixedReaderEntry? {
    val point = FixedLocator.position(locator) ?: return null
    val locations = JSONObject(locator).getJSONObject("locations")
    val pinned = locations.has("x") && locations.has("y") && !locations.has("zoom")
    return FixedReaderEntry(title, point.page, false, point.centerX.takeIf { pinned }, point.centerY.takeIf { pinned })
}

@Composable
private fun DocumentPassword(
    rejected: Boolean,
    submit: (String) -> Unit,
    close: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Unlock PDF") },
        text = {
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                singleLine = true,
                label = { Text("Document password") },
                visualTransformation = PasswordVisualTransformation(),
                isError = rejected,
                supportingText = { if (rejected) Text("That password didn’t unlock this PDF.") },
            )
        },
        confirmButton = {
            TextButton(
                onClick = { submit(password) },
                enabled = password.isNotEmpty(),
            ) { Text("Unlock") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}
