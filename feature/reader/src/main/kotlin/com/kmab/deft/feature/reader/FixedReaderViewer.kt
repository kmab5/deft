package com.kmab.deft.feature.reader

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.kmab.deft.core.designsystem.DeftShapes
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.FixedFit
import com.kmab.deft.core.model.FixedMotion
import com.kmab.deft.core.model.FixedPosition
import com.kmab.deft.core.model.FixedPreferences
import com.kmab.deft.core.model.HighlightColor
import com.kmab.deft.format.fixed.PageSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlin.math.roundToInt

private const val CONTROLS_TIMEOUT_MS = 4500L
internal const val ACCESSIBLE_ZOOM_STEP = 1.5f

@Composable
internal fun FixedReaderViewer(
    source: PageSource,
    format: BookFormat,
    title: String,
    initialPosition: FixedPosition,
    initialPreferences: FixedPreferences,
    entries: List<FixedReaderEntry>,
    onPosition: (FixedPosition, FixedMotion) -> Unit,
    onPreferences: (FixedPreferences) -> Unit,
    onInteraction: () -> Unit,
    onBack: () -> Unit,
    onBookmark: (Int) -> Unit,
    onAddNote: (Int, String, Float?, Float?, HighlightColor) -> Unit,
    onUpdatePin: (Long, HighlightColor, String?) -> Unit,
    initialPin: FixedReaderEntry? = null,
    returnTo: FixedPosition? = null,
    onChromeChanged: (Boolean) -> Unit = {},
    turns: Flow<Int>? = null,
    edgeTaps: Boolean = true,
    onOverlayChanged: (Boolean) -> Unit = {},
    playback: FixedPlaybackSettings = FixedPlaybackSettings(),
) {
    val ui =
        rememberSaveable(source, saver = FixedReaderUi.saver(initialPosition, initialPreferences)) {
            FixedReaderUi(initialPosition, initialPreferences, initialPin).apply { returnTo?.let { history.add(it) } }
        }
    val interact = {
        ui.activityTick++
        onInteraction()
    }
    val change: (FixedPreferences, Boolean) -> Unit = { next, reset ->
        ui.prefs = next
        ui.view?.adjust(next, reset)
        onPreferences(next)
        interact()
    }
    FixedPlaybackEffects(ui, playback)
    FixedViewerEffects(ui, turns, interact, onChromeChanged, onOverlayChanged)
    Box(Modifier.fillMaxSize()) {
        FixedSurface(source, initialPosition, initialPreferences, ui, entries, edgeTaps, interact, onPosition)
        if (ui.picking) {
            PickNoteSpot(Modifier.align(Alignment.TopCenter), ui)
        } else {
            FixedChrome(ui, source.pageCount, title, entries, onBack, onBookmark, interact, change) {
                FixedPlaybackControl(ui, playback, change)
            }
        }
        if (ui.failed && !ui.picking) FailedPage(Modifier.align(Alignment.Center), ui, source.pageCount)
    }
    FixedPanels(source, format, entries, ui, onAddNote, onUpdatePin, change)
}

@Composable
private fun FixedViewerEffects(
    ui: FixedReaderUi,
    turns: Flow<Int>?,
    interact: () -> Unit,
    onChromeChanged: (Boolean) -> Unit,
    onOverlayChanged: (Boolean) -> Unit,
) {
    val accessibility = LocalContext.current.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    val keepVisible = ui.overlayOpen || ui.scrubbing || ui.failed
    LaunchedEffect(ui.chrome, ui.overlayOpen) {
        onChromeChanged(ui.chrome || ui.overlayOpen)
        onOverlayChanged(ui.overlayOpen)
    }
    LaunchedEffect(ui.chrome, keepVisible, ui.activityTick) {
        if (ui.chrome && !keepVisible && !accessibility.isTouchExplorationEnabled) {
            delay(CONTROLS_TIMEOUT_MS)
            ui.chrome = false
        }
    }
    LaunchedEffect(ui.view, turns, ui.overlayOpen) {
        if (!ui.overlayOpen) {
            turns?.collect {
                ui.view?.turn(it)
                interact()
            }
        }
    }
    BackHandler(ui.history.isNotEmpty() && !ui.overlayOpen, ui::returnToLast)
    BackHandler(ui.picking, ui::dismiss)
}

@Composable
private fun FixedSurface(
    source: PageSource,
    initial: FixedPosition,
    prefs: FixedPreferences,
    ui: FixedReaderUi,
    entries: List<FixedReaderEntry>,
    edgeTaps: Boolean,
    interact: () -> Unit,
    onPosition: (FixedPosition, FixedMotion) -> Unit,
) {
    val pins = remember(entries) { groupPagePins(entries) }
    AndroidView(
        factory = { context -> FixedPageCanvas(context, source, initial, prefs).also { ui.view = it } },
        modifier =
            Modifier.fillMaxSize().semantics {
                customActions =
                    listOf(
                        CustomAccessibilityAction("Reader controls") {
                            ui.chrome = true
                            interact()
                            true
                        },
                        CustomAccessibilityAction("Previous page") {
                            ui.view?.turn(-1)
                            interact()
                            true
                        },
                        CustomAccessibilityAction("Next page") {
                            ui.view?.turn(1)
                            interact()
                            true
                        },
                        CustomAccessibilityAction("Zoom in") {
                            ui.zoom(ACCESSIBLE_ZOOM_STEP)
                            true
                        },
                        CustomAccessibilityAction("Zoom out") {
                            ui.zoom(1f / ACCESSIBLE_ZOOM_STEP)
                            true
                        },
                    ) +
                    listOfNotNull(
                        pins[ui.page]?.let { notes ->
                            CustomAccessibilityAction("Read pinned notes on this page") {
                                ui.readPins(notes.mapNotNull { it.noteId })
                                true
                            }
                        },
                    )
            },
        onRelease = { it.release() },
        update = { canvas ->
            canvas.interaction = interact
            canvas.playbackTouch = { ui.touching = it }
            canvas.loading = { page ->
                ui.page = page
                ui.ready = false
                ui.failed = false
                ui.label = null
            }
            canvas.edgeTaps = edgeTaps
            canvas.pin = ui.activePin
            canvas.pagePins = pins
            canvas.openPins = ui::readPins
            canvas.toggleChrome = {
                ui.chrome = !ui.chrome
                interact()
            }
            canvas.changed = { next, reason, bad, shownLabel ->
                ui.zoomPercent = (next.zoom * FIT_ZOOM_PERCENT).roundToInt()
                ui.page = next.page
                ui.label = shownLabel
                ui.failed = bad
                ui.ready = !bad
                onPosition(next, reason)
            }
            canvas.pickPoint = if (ui.picking) ui::setSpot else null
        },
    )
}

@Composable
private fun FixedChrome(
    ui: FixedReaderUi,
    count: Int,
    title: String,
    entries: List<FixedReaderEntry>,
    onBack: () -> Unit,
    onBookmark: (Int) -> Unit,
    interact: () -> Unit,
    change: (FixedPreferences, Boolean) -> Unit,
    playbackControl: @Composable () -> Unit,
) {
    ReaderChrome(
        visible = ui.chrome,
        state =
            ReaderChromeState(
                title = title,
                progress = ui.page.toFloat() / (count - 1).coerceAtLeast(1),
                section = ui.label?.let { "Page $it" } ?: "File page",
                ticks = emptyList(),
                bookmarked = entries.any { it.bookmark && it.page == ui.page },
                rendered = ui.ready,
                canReturn = ui.history.isNotEmpty(),
            ),
        onBack = onBack,
        onContents = { ui.sheet = FixedSheet.CONTENTS },
        onSettings = { ui.sheet = FixedSheet.VIEW },
        onBookmark = {
            onBookmark(ui.page)
            interact()
        },
        onProgress = { ui.go((it * (count - 1)).roundToInt()) },
        onReturn = ui::returnToLast,
        onInteraction = interact,
        onScrubbing = { ui.scrubbing = it },
        primaryTool = {
            IconButton(onClick = { change(ui.prefs.copy(fit = FixedFit.PAGE), true) }) {
                Icon(DeftActionIcons.Compact, "Fit page")
            }
        },
        settingsLabel = "View",
        playbackControl = playbackControl,
        formatProgress = { fraction -> "${(fraction * (count - 1)).roundToInt() + 1} of $count" },
    )
}

@Composable
private fun PickNoteSpot(
    modifier: Modifier,
    ui: FixedReaderUi,
) {
    Surface(modifier.statusBarsPadding().padding(12.dp), shape = DeftShapes.card) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Tap a spot on the page", Modifier.weight(1f, fill = false))
            TextButton(onClick = {
                ui.view
                    ?.camera
                    ?.position
                    ?.let { ui.setSpot(it.page, it.centerX, it.centerY) }
            }) { Text("Use center") }
            IconButton(onClick = ui::dismiss) { Icon(DeftActionIcons.Close, "Cancel choosing a spot") }
        }
    }
}

@Composable
private fun FailedPage(
    modifier: Modifier,
    ui: FixedReaderUi,
    count: Int,
) {
    Surface(modifier.padding(16.dp), shape = DeftShapes.card, shadowElevation = 3.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Page ${ui.page + 1} could not be rendered.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { ui.view?.retry() }) { Text("Retry") }
                if (ui.page + 1 < count) {
                    FilledTonalButton(onClick = { ui.go(ui.page + 1) }) { Text("Next page") }
                }
            }
        }
    }
}

@Composable
private fun FixedPanels(
    source: PageSource,
    format: BookFormat,
    entries: List<FixedReaderEntry>,
    ui: FixedReaderUi,
    onAddNote: (Int, String, Float?, Float?, HighlightColor) -> Unit,
    onUpdatePin: (Long, HighlightColor, String?) -> Unit,
    change: (FixedPreferences, Boolean) -> Unit,
) {
    val go = { ui.sheet = FixedSheet.GO }
    when (ui.sheet) {
        FixedSheet.VIEW ->
            FixedViewSheet(
                ui.prefs,
                format,
                change,
                source,
                jump = ui::go,
                zoomPercent = ui.zoomPercent,
                zoom = ui::zoom,
                playback = {
                    TextButton(onClick = {
                        ui.sheet = null
                        if (ui.playbackSeconds != null) ui.playbackSeconds = null else ui.choosingSpeed = true
                    }) { Text(if (ui.playbackSeconds == null) "Auto-scroll settings" else "Pause auto-scroll") }
                },
                close = ui::dismiss,
            )
        FixedSheet.CONTENTS -> FixedContentsSheet(source, entries, ui.page, ui::go, go, ui::beginNote, ui::dismiss)
        FixedSheet.GO -> FixedGoSheet(source, ui::go, ui::dismiss)
        FixedSheet.PINS ->
            FixedPinnedNotesSheet(
                entries.filter { it.noteId in ui.selectedNoteIds },
                onUpdatePin,
                ui::dismiss,
            )
        FixedSheet.NOTE ->
            FixedNoteSheet(
                ui.notePage,
                ui.noteX != null,
                ui.draft,
                { ui.draft = it },
                whole = { ui.setSpot(ui.notePage, null, null) },
                choose = {
                    ui.picking = true
                    ui.sheet = null
                },
                save = {
                    onAddNote(ui.notePage, ui.draft.trim(), ui.noteX, ui.noteY, ui.draftColor)
                    ui.sheet = null
                },
                close = ui::dismiss,
                color = ui.draftColor,
                changeColor = { ui.draftColor = it },
            )
        null -> Unit
    }
}
