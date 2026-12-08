@file:OptIn(org.readium.r2.shared.ExperimentalReadiumApi::class)

package com.kmab.deft.feature.reader

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kmab.deft.core.database.entity.BookmarkEntity
import com.kmab.deft.core.datastore.LibrarySettingsRepository
import com.kmab.deft.core.datastore.ReaderSettingsRepository
import com.kmab.deft.core.datastore.TrackingSettingsRepository
import com.kmab.deft.core.model.BookState
import com.kmab.deft.core.model.ReaderFont
import com.kmab.deft.core.model.ReaderOpenChoice
import com.kmab.deft.core.model.ReaderPreferences
import com.kmab.deft.core.model.ReadingPosition
import com.kmab.deft.core.model.SearchOptions
import com.kmab.deft.core.model.TrackingPreferences
import com.kmab.deft.feature.readersettings.ReaderFontRepository
import com.kmab.deft.format.readium.OpenedEpub
import com.kmab.deft.format.readium.ReaderOpenException
import com.kmab.deft.library.notes.NotesRepository
import com.kmab.deft.library.scanner.BookRepository
import com.kmab.deft.library.scanner.ReaderBookPreparation
import com.kmab.deft.tracking.StatsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.services.locateProgression
import javax.inject.Inject

internal data class ReaderSession(
    val bookId: Long,
    val title: String,
    val opened: OpenedEpub,
    val fonts: List<ReaderFont>,
    val positions: List<Locator>,
    val initialLocator: Locator?,
    val converterVersion: Int? = null,
    val initialReattachment: Long? = null,
    val openingScroll: Boolean? = null,
    val peekReturn: Locator? = null,
) {
    val chapters by lazy { ChapterLabels(opened.publication.tableOfContents, opened.publication.readingOrder) }
    val chapterTicks by lazy {
        positions
            .distinctBy { it.href }
            .filter { chapters.startsChapter(it.href) }
            .mapNotNull { it.locations.totalProgression?.toFloat() }
    }
    val reflowable: Boolean get() = opened.publication.metadata.layout != org.readium.r2.shared.publication.Layout.FIXED
}

internal data class ReaderState(
    val loading: Boolean = true,
    val preparing: Boolean = false,
    val error: String? = null,
    val session: ReaderSession? = null,
    val locator: Locator? = null,
    val rendered: Boolean = false,
    val canReturn: Boolean = false,
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val openingChoice: BookState? = null,
    val choosing: Boolean = false,
    val completedBookId: Long? = null,
)

@HiltViewModel
// Reader UI actions delegate to the opening, tracking, navigation and bookmark modules.
@Suppress("TooManyFunctions")
internal class ReaderViewModel
    @Inject
    @Suppress("LongParameterList") // Hilt injects the independent reader and library settings repositories explicitly.
    constructor(
        @ApplicationContext private val context: Context,
        private val books: BookRepository,
        private val settings: ReaderSettingsRepository,
        librarySettings: LibrarySettingsRepository,
        private val fonts: ReaderFontRepository,
        private val writer: ReaderPositionWriter,
        private val events: ReaderEvents,
        private val tracking: ReaderTracking,
        trackingSettings: TrackingSettingsRepository,
        private val launcher: ReaderLauncher,
        notes: NotesRepository,
        private val stats: StatsRepository,
        private val preparation: ReaderBookPreparation,
    ) : ViewModel() {
        private val mutableState = MutableStateFlow(ReaderState())
        val state = mutableState.asStateFlow()
        val trackingState = tracking.state
        val trackingPreferences =
            trackingSettings.preferences.stateIn(
                viewModelScope,
                SharingStarted.Eagerly,
                TrackingPreferences(),
            )
        private val bookScroll = MutableStateFlow<Boolean?>(null)
        val preferences =
            combine(settings.preferences, bookScroll) { global, scroll ->
                if (scroll == null) global else global.copy(scroll = scroll)
            }.stateIn(viewModelScope, SharingStarted.Eagerly, ReaderPreferences())
        val themes = settings.customThemes.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
        val advancedSearch =
            librarySettings.settings
                .map { it.advancedSearch }
                .distinctUntilChanged()
                .stateIn(viewModelScope, SharingStarted.Eagerly, false)
        private val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
        val notices = messages.asSharedFlow()
        val interaction = ReaderInteraction(mutableState, preferences, writer, events)
        val search = ReaderSearch(viewModelScope)
        val reattachment = PassageReattachment(viewModelScope, notes, ::notice)
        val annotations = ReaderAnnotations(viewModelScope, notes, ::notice)
        private var started = false
        private var pendingSession: ReaderSession? = null

        /** Whether a Notes launch is still a peek, including one waiting behind the reading choice. */
        val peeking: Boolean get() = interaction.peeking || pendingSession?.peekReturn != null

        init {
            viewModelScope.launch { writer.failures.collect { notice(it) } }
            viewModelScope.launch { tracking.failures.collect { notice(it) } }
            viewModelScope.launch {
                advancedSearch.collect { enabled ->
                    if (!enabled && search.state.value.options != SearchOptions()) search.options(SearchOptions())
                }
            }
        }

        // Untrusted format/provider failures become actionable UI errors; cancellation remains cancellation.
        @Suppress("TooGenericExceptionCaught")
        fun open(
            bookId: Long,
            restored: String?,
            peek: Boolean = false,
            allowIgnored: Boolean = false,
        ) {
            if (started) return
            started = true
            viewModelScope.launch {
                try {
                    reattachment.restoreRequest(restored)
                    val snapshot = tracking.prepare(bookId)
                    val defaults = settings.preferences.first()
                    val session =
                        ReaderSessionLoader(context, books, fonts, preparation, allowIgnored)
                            .load(bookId, restored, defaults, peek) {
                                mutableState.update { it.copy(preparing = true) }
                            }
                    bookScroll.value = session.openingScroll
                    tracking.navigation(
                        session.positions.size,
                        session.opened.publication.metadata.layout == org.readium.r2.shared.publication.Layout.FIXED,
                    )
                    val gate = requiresReadingChoice(snapshot.state)
                    pendingSession = session.takeIf { gate }
                    mutableState.update {
                        it.copy(
                            loading = false,
                            session = session.takeUnless { gate },
                            locator = session.initialLocator,
                            openingChoice = snapshot.state.takeIf { gate },
                        )
                    }
                    if (!gate) session.peekReturn?.let(interaction::peek)
                    session.initialReattachment?.let(reattachment::begin)
                    annotations.observe(bookId, session)
                    books.recordOpened(bookId)
                    books.observeBookmarks(bookId).collect { bookmarks ->
                        mutableState.update { it.copy(bookmarks = bookmarks) }
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    mutableState.update { it.copy(loading = false, error = error.readableMessage()) }
                }
            }
        }

        fun afterPendingTracking(action: () -> Unit) = tracking.afterPending(action)

        fun listening(
            bookId: Long,
            speaking: Boolean,
        ) = tracking.listening(bookId, speaking)

        fun measuredPace(bookId: Long) =
            stats.observe().map { history -> history.book(bookId).pagesPerHour ?: history.overallPagesPerHour }

        fun changeReadingMode(scroll: Boolean) =
            action {
                val id = state.value.session?.bookId ?: return@action
                if (bookScroll.value == null) {
                    settings.update { it.copy(scroll = scroll) }
                } else {
                    books.setBookScroll(id, scroll)
                    bookScroll.value = scroll
                }
            }

        fun saveAutoScrollPace(
            measured: Boolean,
            seconds: Int,
        ) = action { settings.update { it.copy(autoScrollMeasured = measured, autoScrollSeconds = seconds) } }

        fun chooseReading(choice: ReaderOpenChoice) {
            if (state.value.choosing) return
            mutableState.update { it.copy(choosing = true) }
            action {
                try {
                    val pending = pendingSession ?: return@action
                    tracking.choose(choice)
                    val reset = choice == ReaderOpenChoice.RE_READ || choice == ReaderOpenChoice.START_OVER
                    val session =
                        if (reset) {
                            pending.copy(
                                initialLocator = pending.opened.publication.locateProgression(0.0),
                                peekReturn = null,
                            )
                        } else {
                            pending
                        }
                    pendingSession = null
                    mutableState.update {
                        it.copy(
                            session = session,
                            locator = session.initialLocator,
                            openingChoice = null,
                        )
                    }
                    session.peekReturn?.let(interaction::peek)
                } finally {
                    mutableState.update { it.copy(choosing = false) }
                }
            }
        }

        fun declineFinish() = tracking.dismissFinishPrompt()

        fun finishReading() {
            if (state.value.choosing) return
            mutableState.update { it.copy(choosing = true) }
            action {
                try {
                    val id = tracking.finish()
                    launcher.completed(id)
                    mutableState.update { it.copy(completedBookId = id) }
                } finally {
                    mutableState.update { it.copy(choosing = false) }
                }
            }
        }

        suspend fun progressionLocator(progress: Float): Locator? =
            state.value.session
                ?.opened
                ?.publication
                ?.locateProgression(progress.toDouble())

        fun toggleBookmark() {
            val current = state.value
            val locator = current.locator ?: return
            val session = current.session ?: return
            val existing = current.bookmarks.firstOrNull { bookmarkMatches(it, locator) }
            action {
                if (existing != null) {
                    books.removeBookmark(existing.id)
                    notice("Bookmark removed.")
                } else {
                    books.addBookmark(session.bookId, locator.toPosition(), locator.title ?: "Bookmark")
                    notice("Bookmark added. Name it in Contents → Bookmarks.")
                }
            }
        }

        fun renameBookmark(
            id: Long,
            label: String,
        ) = action { books.renameBookmark(id, label) }

        fun removeBookmark(id: Long) = action { books.removeBookmark(id) }

        fun notice(message: String) {
            messages.tryEmit(message)
        }

        private fun action(block: suspend () -> Unit) {
            viewModelScope.launch {
                try {
                    block()
                } catch (
                    cancel: CancellationException,
                ) {
                    throw cancel
                } catch (_: Exception) {
                    notice("That change could not be saved. Please try again.")
                }
            }
        }

        override fun onCleared() {
            interaction.visibility(false)
            search.cancel()
            pendingSession?.opened?.close()
            state.value.session
                ?.opened
                ?.close()
        }
    }

internal fun parseLocator(json: String?): Locator? =
    json?.let {
        runCatching { Locator.fromJSON(JSONObject(it)) }.getOrNull()
    }

internal fun Locator.toPosition() =
    ReadingPosition(toJSON().toString(), (locations.totalProgression ?: 0.0).coerceIn(0.0, 1.0), locations.position)

internal fun bookmarkMatches(
    bookmark: BookmarkEntity,
    locator: Locator,
): Boolean =
    bookmark.locator == locator.toJSON().toString() || parseLocator(bookmark.locator)?.let {
        it.href == locator.href &&
            kotlin.math.abs((it.locations.progression ?: 0.0) - (locator.locations.progression ?: 0.0)) <
            BOOKMARK_PROGRESSION_TOLERANCE
    } == true

private fun Exception.readableMessage(): String =
    when (this) {
        is ReaderOpenException -> message.orEmpty()
        is SecurityException -> "Deft no longer has access to this folder. Reconnect it in Library settings."
        else -> "This book could not be read. Check the file and available storage, then try again."
    }

private const val BOOKMARK_PROGRESSION_TOLERANCE = 0.001
