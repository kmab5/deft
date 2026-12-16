package com.kmab.deft.feature.book

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kmab.deft.core.database.model.BookDetails
import com.kmab.deft.core.datastore.TrackingSettingsRepository
import com.kmab.deft.core.model.BookState
import com.kmab.deft.core.model.BookTrackingSnapshot
import com.kmab.deft.library.scanner.BookRepository
import com.kmab.deft.tracking.BookStats
import com.kmab.deft.tracking.RatingRepository
import com.kmab.deft.tracking.ReadThroughRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

data class BookDetailState(
    val details: BookDetails? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val busy: Boolean = false,
    val forgotten: Boolean = false,
    val tracking: BookTrackingSnapshot? = null,
    val celebrations: Boolean = true,
    val celebrate: Boolean = false,
    val metrics: BookStats? = null,
)

@HiltViewModel
class BookDetailViewModel
    @Inject
    constructor(
        private val savedState: SavedStateHandle,
        private val books: BookRepository,
        private val history: ReadThroughRepository,
        private val ratings: RatingRepository,
        private val preferences: TrackingSettingsRepository,
        private val moments: FinishMoments,
    ) : ViewModel() {
        private val bookId = checkNotNull(savedState.get<Long>("bookId"))
        private val error = MutableStateFlow<String?>(null)
        private val busy = MutableStateFlow(false)
        private val edits = Mutex()
        private var pendingEdits = 0
        private val forgotten = MutableStateFlow(false)
        private val celebrate = savedState.getStateFlow("celebrate", false)
        private val content =
            combine(
                books.observeBook(bookId),
                history.observe(bookId),
                preferences.preferences,
                moments.bookStatistics(bookId),
            ) { book, snapshot, prefs, statistics ->
                BookDetailState(
                    book,
                    loading = false,
                    tracking = snapshot,
                    celebrations = prefs.celebrations,
                    metrics = statistics,
                )
            }
        val state =
            combine(content, error, busy, forgotten, celebrate) { value, message, working, removed, finish ->
                value.copy(error = message, busy = working, forgotten = removed, celebrate = finish)
            }.catch { failure ->
                if (failure is CancellationException) throw failure
                emit(BookDetailState(loading = false, error = "Couldn't load this book. Go back and try again."))
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(BOOK_STOP_TIMEOUT), BookDetailState())

        val metadataActions =
            BookMetadataActions(
                authors = { names -> act { books.editAuthorCredits(bookId, names) } },
                identifier = { old, updated -> act { books.editIdentifier(old, updated) } },
                contributor = { old, updated -> act { books.editContributor(old, updated) } },
            )

        val actions =
            BookTrackingActions(
                setState = { target, at, confirm ->
                    act {
                        history.setState(bookId, target, at, confirm)
                        if (target == BookState.FINISHED) savedState["celebrate"] = true
                    }
                },
                editDates = { id, start, end -> act { history.editDates(id, start, end) } },
                delete = { id -> act { history.delete(id) } },
                rating = { value -> act { ratings.setBookRating(bookId, value) } },
                readRating = { id, value -> act { ratings.rateReadThrough(bookId, id, value) } },
                favorite = { value -> act { ratings.update(bookId) { it.copy(favorite = value) } } },
                review = { value -> act { ratings.update(bookId) { it.copy(review = value) } } },
            )

        internal suspend fun finishMoment(readThrough: com.kmab.deft.core.model.ReadThrough) =
            moments.forFinish(
                bookId,
                readThrough,
                savedState
                    .get<Long>("visitStart")
                    ?.takeIf {
                        it >= 0
                    }?.let(java.time.Instant::ofEpochMilli),
            )

        fun dismissCelebration() {
            savedState["celebrate"] = false
            savedState["visitStart"] = -1L
        }

        fun setIgnored(ignored: Boolean) = act { books.setIgnored(bookId, ignored) }

        fun forget() =
            act {
                books.forget(bookId)
                forgotten.value = true
            }

        fun dismissError() {
            error.value = null
        }

        private fun act(action: suspend () -> Unit) {
            pendingEdits++
            busy.value = true
            viewModelScope.launch {
                try {
                    edits.withLock { action() }
                } catch (
                    cancelled: CancellationException,
                ) {
                    throw cancelled
                } catch (_: IllegalArgumentException) {
                    error.value =
                        "Couldn't save these dates. The end must be on or after the start."
                } catch (
                    _: java.io.IOException,
                ) {
                    error.value = "Couldn't save this change. Try again."
                } catch (
                    _: android.database.sqlite.SQLiteException,
                ) {
                    error.value = "Couldn't save this change. Try again."
                } finally {
                    pendingEdits--
                    busy.value = pendingEdits > 0
                }
            }
        }
    }

private const val BOOK_STOP_TIMEOUT = 5_000L
