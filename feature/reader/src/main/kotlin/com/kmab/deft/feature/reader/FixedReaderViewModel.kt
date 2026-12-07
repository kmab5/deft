package com.kmab.deft.feature.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kmab.deft.core.database.entity.BookmarkEntity
import com.kmab.deft.core.database.fixedPreferences
import com.kmab.deft.core.datastore.ReaderSettingsRepository
import com.kmab.deft.core.model.BookState
import com.kmab.deft.core.model.FixedFit
import com.kmab.deft.core.model.FixedMotion
import com.kmab.deft.core.model.FixedPosition
import com.kmab.deft.core.model.FixedPreferences
import com.kmab.deft.core.model.HighlightColor
import com.kmab.deft.core.model.ReaderOpenChoice
import com.kmab.deft.core.model.ReadingPosition
import com.kmab.deft.core.model.fixedStart
import com.kmab.deft.library.notes.HighlightDraft
import com.kmab.deft.library.notes.NoteEntry
import com.kmab.deft.library.notes.NoteFilter
import com.kmab.deft.library.notes.NoteType
import com.kmab.deft.library.notes.NotesRepository
import com.kmab.deft.library.scanner.BookRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

internal data class FixedReaderState(
    val ready: Boolean = false,
    val position: FixedPosition = FixedPosition(),
    val prefs: FixedPreferences = FixedPreferences(true, FixedFit.WIDTH),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val notes: List<NoteEntry> = emptyList(),
    val openingChoice: BookState? = null,
    val choosing: Boolean = false,
    val completed: Boolean = false,
    val returnTo: FixedPosition? = null,
    val peeking: Boolean = false,
)

@HiltViewModel
@Suppress("TooManyFunctions")
internal class FixedReaderViewModel
    @Inject
    constructor(
        private val books: BookRepository,
        private val annotations: NotesRepository,
        private val settings: ReaderSettingsRepository,
        private val writer: ReaderPositionWriter,
        private val tracking: ReaderTracking,
        private val launcher: ReaderLauncher,
    ) : ViewModel() {
        private val mutable = MutableStateFlow(FixedReaderState())
        val state = mutable.asStateFlow()
        val trackingState = tracking.state
        private val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
        val notices = messages.asSharedFlow()
        private var book = 0L
        private var pages = 0
        private var shown = false
        private var rendered = false
        private var active = false
        private var pendingSave: Job? = null

        init {
            viewModelScope.launch { writer.failures.collect { messages.emit(it) } }
            viewModelScope.launch { tracking.failures.collect { messages.emit(it) } }
        }

        suspend fun prepare(
            bookId: Long,
            count: Int,
            comicRtl: Boolean = false,
            jump: String? = null,
        ) {
            if (book == bookId && state.value.ready) return
            require(count > 0)
            val details = requireNotNull(books.getBook(bookId)).book
            val snapshot = tracking.prepare(bookId)
            book = bookId
            pages = count
            tracking.navigation(count, true)
            val prefs =
                fixedPreferences(details.readerPrefsJson) ?: settings.preferences
                    .first()
                    .fixedStart(details.format, comicRtl)
                    .also { books.setFixedPreferences(bookId, it) }
            val saved = FixedLocator.position(details.currentLocator)?.takeIf { it.page < count }
            val target = FixedLocator.position(jump)?.takeIf { it.page < count }
            val initial = target ?: saved ?: prefs.startPosition()
            // A Notes launch peeks at its page: the saved place stays put and becomes the way back.
            val returnTo = saved?.takeIf { target != null && target != saved }
            books.recordOpened(book)
            mutable.value =
                FixedReaderState(
                    true,
                    initial,
                    prefs,
                    openingChoice = snapshot.state.takeIf(::requiresReadingChoice),
                    returnTo = returnTo,
                    peeking = returnTo != null,
                )
            viewModelScope.launch {
                books.observeBookmarks(bookId).collect { rows ->
                    mutable.update { it.copy(bookmarks = rows) }
                }
            }
            viewModelScope.launch {
                annotations.observe(NoteFilter(bookId = bookId, type = NoteType.NOTE)).collect { rows ->
                    mutable.update { it.copy(notes = rows) }
                }
            }
        }

        fun visible(value: Boolean) {
            val saves = rendered && state.value.ready && !state.value.peeking
            if (!value && saves) savePosition()
            shown = value
            syncVisibility()
        }

        private fun syncVisibility() {
            val next = shown && rendered && state.value.openingChoice == null && !state.value.completed
            if (next == active || book == 0L) return
            active = next
            tracking.accept(ReaderEvent.Visibility(book, FixedLocator.reading(state.value.position, pages), active))
        }

        fun moved(
            position: FixedPosition,
            motion: FixedMotion,
        ) {
            if (!state.value.ready || position.page !in 0 until pages || state.value.openingChoice != null) return
            val previous = state.value.position
            val wasRendered = rendered
            rendered = motion != FixedMotion.FAILED
            if (motion == FixedMotion.FAILED) {
                syncVisibility()
                return
            }
            mutable.update { it.copy(position = position, peeking = it.peeking && !it.leavesPeek(position, motion)) }
            val reading = FixedLocator.reading(position, pages)
            if (active && wasRendered) trackMove(motion, previous.page != position.page, reading)
            syncVisibility()
            val saving = !state.value.peeking
            if (saving && (!wasRendered || previous.page != position.page)) {
                savePosition()
            } else if (saving && position != previous && pendingSave == null) {
                pendingSave =
                    viewModelScope.launch {
                        delay(VIEW_SAVE_INTERVAL_MS)
                        pendingSave = null
                        savePosition()
                    }
            }
        }

        private var lastAutomaticPage: Int? = null

        private fun trackMove(
            motion: FixedMotion,
            changedPage: Boolean,
            reading: ReadingPosition,
        ) {
            val automatic = motion == FixedMotion.AUTO
            if (automatic && lastAutomaticPage == state.value.position.page) return
            lastAutomaticPage =
                state.value.position.page
                    .takeIf { automatic }
            val event =
                when {
                    automatic -> ReaderEvent.AutoLocation(book, reading)
                    motion == FixedMotion.TURN && changedPage -> ReaderEvent.PageTurn(book, reading)
                    motion == FixedMotion.INSPECT && changedPage -> ReaderEvent.Inspect(book, reading)
                    motion == FixedMotion.INSPECT -> null
                    else -> ReaderEvent.Location(book, reading)
                }
            event?.let(tracking::accept)
        }

        private fun savePosition() {
            pendingSave?.cancel()
            pendingSave = null
            writer.save(book, FixedLocator.reading(state.value.position, pages))
        }

        fun preferences(value: FixedPreferences) {
            if (!state.value.ready || value == state.value.prefs) return
            mutable.update { it.copy(prefs = value) }
            writer.preferences(book, value)
        }

        fun resume() {
            if (active) tracking.accept(ReaderEvent.Resume(book, FixedLocator.reading(state.value.position, pages)))
        }

        fun interaction() {
            lastAutomaticPage = null
            if (active) tracking.accept(ReaderEvent.Inspect(book, FixedLocator.reading(state.value.position, pages)))
        }

        fun afterPendingTracking(action: () -> Unit) = tracking.afterPending(action)

        fun choose(choice: ReaderOpenChoice) =
            gatedAction {
                tracking.choose(choice)
                val reset = choice == ReaderOpenChoice.RE_READ || choice == ReaderOpenChoice.START_OVER
                mutable.update {
                    it.copy(
                        openingChoice = null,
                        position = if (reset) it.prefs.startPosition() else it.position,
                        returnTo = it.returnTo.takeUnless { reset },
                        peeking = it.peeking && !reset,
                    )
                }
                syncVisibility()
            }

        fun declineFinish() = tracking.dismissFinishPrompt()

        fun finish() =
            gatedAction {
                launcher.completed(tracking.finish())
                mutable.update { it.copy(completed = true) }
                syncVisibility()
            }

        private fun gatedAction(block: suspend () -> Unit) {
            if (state.value.choosing) return
            mutable.update { it.copy(choosing = true) }
            action {
                try {
                    block()
                } finally {
                    mutable.update { it.copy(choosing = false) }
                }
            }
        }

        fun toggleBookmark(page: Int) {
            if (page !in 0 until pages) return
            action {
                val position = FixedLocator.reading(FixedPosition(page), pages)
                val added = books.toggleBookmark(book, position, "Page ${page + 1}")
                messages.emit(if (added) "Bookmark added." else "Bookmark removed.")
            }
        }

        fun updatePin(
            id: Long,
            color: HighlightColor,
            note: String?,
        ) {
            action { annotations.updatePin(book, id, color, note) }
        }

        fun addNote(
            page: Int,
            text: String,
            x: Float? = null,
            y: Float? = null,
            color: HighlightColor = HighlightColor.PURPLE,
        ) {
            if (page !in 0 until pages || text.isBlank()) return
            action {
                val position = FixedLocator.reading(FixedPosition(page), pages)
                annotations.saveHighlight(
                    HighlightDraft(
                        bookId = book,
                        locator = FixedLocator.note(page, x, y),
                        text = "Page ${page + 1}",
                        note = text.trim(),
                        color = if (x == null) HighlightColor.NONE else color,
                        totalProgression = position.totalProgression,
                    ),
                )
                messages.emit("Page note saved.")
            }
        }

        @Suppress("TooGenericExceptionCaught")
        private fun action(block: suspend () -> Unit) {
            viewModelScope.launch {
                try {
                    block()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    messages.emit("That change could not be saved. Please try again.")
                }
            }
        }

        override fun onCleared() = visible(false)

        private companion object {
            const val VIEW_SAVE_INTERVAL_MS = 500L
        }
    }

private fun FixedPreferences.startPosition() = FixedPosition(centerX = if (rtl) 1f else 0f, centerY = 0f)

/** Reading on from a peeked note, or going back to the saved page, resumes position saving. */
private fun FixedReaderState.leavesPeek(
    next: FixedPosition,
    motion: FixedMotion,
): Boolean =
    when (motion) {
        FixedMotion.TURN, FixedMotion.AUTO -> next.page != position.page
        FixedMotion.JUMP -> next.page == returnTo?.page
        else -> false
    }
