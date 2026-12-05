package com.kmab.deft.feature.reader

import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import com.kmab.deft.core.model.FixedMotion
import com.kmab.deft.core.model.FixedPosition
import com.kmab.deft.core.model.FixedPreferences
import com.kmab.deft.core.model.HighlightColor
import kotlin.math.roundToInt

internal enum class FixedSheet { VIEW, CONTENTS, GO, NOTE, PINS }

internal const val FIT_ZOOM_PERCENT = 100
private const val MAX_JUMP_HISTORY = 64

internal class FixedReaderUi(
    initial: FixedPosition,
    preferences: FixedPreferences,
    initialPin: FixedReaderEntry?,
) {
    var view by mutableStateOf<FixedPageCanvas?>(null)
    var prefs by mutableStateOf(preferences)
    var zoomPercent by mutableIntStateOf((initial.zoom * FIT_ZOOM_PERCENT).roundToInt())
    var page by mutableIntStateOf(initial.page)
    var label by mutableStateOf<String?>(null)
    var ready by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var chrome by mutableStateOf(true)
    var sheet by mutableStateOf<FixedSheet?>(null)
    var picking by mutableStateOf(false)
    var notePage by mutableIntStateOf(initial.page)
    var noteX by mutableStateOf<Float?>(null)
    var noteY by mutableStateOf<Float?>(null)
    var draftColor by mutableStateOf(HighlightColor.PURPLE)
    var draft by mutableStateOf("")
    var selectedNoteIds by mutableStateOf(emptyList<Long>())

    fun readPins(ids: List<Long>) {
        selectedNoteIds = ids
        sheet = FixedSheet.PINS
        activityTick++
    }

    var activePin by mutableStateOf(initialPin)
    val history = mutableStateListOf<FixedPosition>()
    var activityTick by mutableIntStateOf(0)
    var scrubbing by mutableStateOf(false)
    var choosingSpeed by mutableStateOf(false)
    var lastPlaybackSeconds by mutableStateOf<Int?>(null)
    var playbackSeconds by mutableStateOf<Int?>(null)
    var touching by mutableStateOf(false)
    val overlayOpen get() = sheet != null || picking || choosingSpeed

    fun dismiss() {
        sheet = if (picking) FixedSheet.NOTE else null
        picking = false
        activityTick++
    }

    fun jump(target: FixedPosition) {
        view?.let {
            if (it.camera.position != target) {
                if (history.size == MAX_JUMP_HISTORY) history.removeAt(0)
                history.add(it.camera.position)
                it.jump(target, FixedMotion.JUMP)
            }
        }
        sheet = null
        activityTick++
    }

    fun go(page: Int) {
        view?.let { jump(it.camera.target(page)) }
    }

    fun go(entry: FixedReaderEntry) {
        activePin = entry.takeIf { it.x != null && it.y != null }
        view?.let {
            it.pin = activePin
            val dest = it.camera.target(entry.page)
            jump(dest.copy(centerX = entry.x ?: dest.centerX, centerY = entry.y ?: dest.centerY))
        }
    }

    fun returnToLast() {
        if (history.isNotEmpty()) view?.jump(history.removeAt(history.lastIndex), FixedMotion.JUMP)
        activePin = null
        activityTick++
    }

    fun beginNote() {
        draftColor = HighlightColor.PURPLE
        draft = ""
        setSpot(page, null, null)
    }

    fun setSpot(
        page: Int,
        x: Float?,
        y: Float?,
    ) {
        notePage = page
        noteX = x
        noteY = y
        picking = false
        sheet = FixedSheet.NOTE
    }

    fun zoom(factor: Float) {
        view?.let { it.zoom(factor, it.width / 2f, it.height / 2f) }
        activityTick++
    }

    companion object {
        fun saver(
            initial: FixedPosition,
            prefs: FixedPreferences,
        ) = Saver<FixedReaderUi, Bundle>(
            save = { state ->
                Bundle().apply {
                    state.lastPlaybackSeconds?.let { putInt("playbackInterval", it) }
                    putBoolean("chrome", state.chrome)
                    putString("sheet", state.sheet?.name)
                    putBoolean("picking", state.picking)
                    putString("draftColor", state.draftColor.name)
                    putString("draft", state.draft)
                    putLongArray("pinIds", state.selectedNoteIds.toLongArray())
                    putInt("page", state.notePage)
                    state.noteX?.let { putFloat("x", it) }
                    state.noteY?.let { putFloat("y", it) }
                    state.activePin?.let { putBundle("selectedPin", it.toBundle()) }
                    putParcelableArrayList("history", ArrayList(state.history.map { it.toBundle() }))
                }
            },
            restore = { bundle ->
                FixedReaderUi(initial, prefs, bundle.getBundle("selectedPin")?.toPin()).apply {
                    lastPlaybackSeconds = bundle.getInt("playbackInterval").takeIf { it > 0 }
                    chrome = bundle.getBoolean("chrome")
                    sheet = bundle.getString("sheet")?.let(FixedSheet::valueOf)
                    picking = bundle.getBoolean("picking")
                    draftColor = bundle.getString("draftColor")?.let(HighlightColor::valueOf) ?: HighlightColor.PURPLE
                    draft = bundle.getString("draft").orEmpty()
                    selectedNoteIds = bundle.getLongArray("pinIds")?.toList().orEmpty()
                    notePage = bundle.getInt("page")
                    noteX = bundle.getFloat("x").takeIf { bundle.containsKey("x") }
                    noteY = bundle.getFloat("y").takeIf { bundle.containsKey("y") }
                    @Suppress("DEPRECATION")
                    bundle.getParcelableArrayList<Bundle>("history")?.mapTo(history) { it.toPosition() }
                }
            },
        )
    }
}

private fun FixedPosition.toBundle() =
    Bundle().apply {
        putInt("page", page)
        putFloat("zoom", zoom)
        putFloat("x", centerX)
        putFloat("y", centerY)
    }

private fun Bundle.toPosition() = FixedPosition(getInt("page"), getFloat("zoom"), getFloat("x"), getFloat("y"))

private fun FixedReaderEntry.toBundle() =
    Bundle().apply {
        putString("title", title)
        putInt("page", page)
        putBoolean("bookmark", bookmark)
        x?.let { putFloat("x", it) }
        y?.let { putFloat("y", it) }
    }

private fun Bundle.toPin() =
    FixedReaderEntry(
        getString("title").orEmpty(),
        getInt("page"),
        getBoolean("bookmark"),
        getFloat("x").takeIf { containsKey("x") },
        getFloat("y").takeIf { containsKey("y") },
    )
