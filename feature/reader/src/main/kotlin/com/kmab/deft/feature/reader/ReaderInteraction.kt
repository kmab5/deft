package com.kmab.deft.feature.reader

import android.os.SystemClock
import com.kmab.deft.core.model.ReaderPreferences
import com.kmab.deft.core.model.ReadingPosition
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.readium.r2.shared.publication.Locator

/**
 * Owns navigator generations and user-interaction classification, independently of opening books.
 * Navigator and lifecycle callbacks share one classification and visibility state.
 */
@Suppress("TooManyFunctions")
internal class ReaderInteraction(
    private val state: MutableStateFlow<ReaderState>,
    private val preferences: StateFlow<ReaderPreferences>,
    private val writer: ReaderPositionWriter,
    private val events: ReaderEvents,
) {
    private val navigation = ReadingNavigation<Locator>()
    private var generation = 0L

    /** A Notes launch shows its target without moving the saved reading position until the reader reads on. */
    var peeking = false
        private set

    private val visibility =
        ReaderVisibility { visible ->
            val current = state.value
            emitVisibility(current, events, visible)
            if (!visible) {
                navigation.cancelInput()
                val position = current.locator?.toPosition()
                val session = current.session
                if (position != null && session != null && !peeking) writer.save(session.bookId, position)
            }
        }
    private val visible get() = visibility.visible

    fun attachNavigator(): Long {
        generation++
        renderingFailed()
        return generation
    }

    fun detachNavigator(token: Long) {
        if (token == generation) {
            generation++
            renderingFailed()
        }
    }

    fun rendered(
        token: Long,
        locator: Locator,
        automatic: Boolean = false,
    ) {
        if (token != generation) return
        if (!state.value.rendered) {
            val opened = state.value.session
            if (opened != null && !peeking) {
                writer.save(opened.bookId, locator.forVersion(opened.converterVersion).toPosition())
            }
            state.update { it.copy(rendered = true, locator = locator.forVersion(it.session?.converterVersion)) }
            visibility.rendered(true)
        }
        location(token, locator, automatic)
    }

    fun location(
        token: Long,
        locator: Locator,
        automatic: Boolean = false,
    ) {
        val current = state.value
        val session = current.session
        if (token != generation || session == null) return
        val tagged = locator.forVersion(session.converterVersion)
        state.update { it.copy(locator = tagged) }
        if (automatic) navigation.cancelInput()
        val motion = navigation.arrived(locator, SystemClock.elapsedRealtime())
        if (!current.rendered) return
        val position = tagged.toPosition()
        val moved = current.locator != tagged
        // A manual turn or scroll, or playback the reader started, reads on from a peeked note.
        if (moved && (automatic || motion != null)) peeking = false
        if (moved && !peeking) writer.save(session.bookId, position)
        if (visible) events.emit(locationEvent(session.bookId, position, automatic, motion))
    }

    private fun locationEvent(
        bookId: Long,
        position: ReadingPosition,
        automatic: Boolean,
        motion: ReadingMotion?,
    ): ReaderEvent =
        when {
            automatic -> ReaderEvent.AutoLocation(bookId, position)
            motion == ReadingMotion.PAGE -> ReaderEvent.PageTurn(bookId, position)
            motion == ReadingMotion.SCROLL -> ReaderEvent.ScrollStep(bookId, position)
            else -> ReaderEvent.Location(bookId, position)
        }

    fun userInput() = navigation.userInput(preferences.value.scroll, SystemClock.elapsedRealtime())

    fun preferencesChanged() = navigation.cancelInput()

    fun beforeJump() {
        announceJump()
        navigation.jumpFrom(state.value.locator)
        state.update { it.copy(canReturn = navigation.returnPoint != null) }
    }

    fun returnPoint(): Locator? =
        navigation.takeReturnPoint().also {
            if (it != null) announceJump()
            // The last way back from a peek is the saved place itself, so saving resumes there.
            if (navigation.returnPoint == null) peeking = false
            state.update { it.copy(canReturn = navigation.returnPoint != null) }
        }

    /** Offers the saved place as the way back from a Notes launch and suspends saving until reading resumes. */
    fun peek(returnTo: Locator) {
        navigation.jumpFrom(returnTo)
        peeking = true
        state.update { it.copy(canReturn = navigation.returnPoint != null) }
    }

    /** Read-aloud started from a peeked note reads on from it, however the renderer reports its motion. */
    fun readOn() {
        if (!peeking) return
        peeking = false
        val current = state.value
        val position = current.locator?.toPosition()
        if (current.rendered && position != null) current.session?.let { writer.save(it.bookId, position) }
    }

    private fun announceJump() {
        val current = state.value
        val book = current.session ?: return
        current.locator?.let { events.emit(ReaderEvent.Jump(book.bookId, it.toPosition())) }
    }

    fun selection(locator: Locator) {
        if (visible && state.value.rendered) {
            state.value.session?.let { events.emit(ReaderEvent.Selection(it.bookId, locator.toPosition())) }
        }
    }

    fun resumeReading() {
        val current = state.value
        val book = current.session?.bookId
        val position = current.locator?.toPosition()
        if (visible && current.rendered) {
            if (book != null && position != null) events.emit(ReaderEvent.Resume(book, position))
        }
    }

    fun renderingFailed() {
        visibility.rendered(false)
        state.update { it.copy(rendered = false) }
        navigation.cancelInput()
    }

    fun obscured(value: Boolean) = visibility.obscured(value)

    fun visibility(isVisible: Boolean) = visibility.resumed(isVisible)
}

private fun emitVisibility(
    state: ReaderState,
    events: ReaderEvents,
    visible: Boolean,
) {
    state.session?.let { events.emit(ReaderEvent.Visibility(it.bookId, state.locator?.toPosition(), visible)) }
}
