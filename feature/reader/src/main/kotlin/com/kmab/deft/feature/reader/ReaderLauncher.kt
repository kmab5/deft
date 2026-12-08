package com.kmab.deft.feature.reader

import android.content.Context
import android.content.Intent
import com.kmab.deft.core.datastore.ReaderSettingsRepository
import com.kmab.deft.core.model.LayoutKind
import com.kmab.deft.library.scanner.BookRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

data class ReadingVisit(
    val bookId: Long,
    val startedAt: Instant,
)

@Singleton
class ReaderLauncher
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val settings: ReaderSettingsRepository,
        private val books: BookRepository,
    ) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var pendingLaunch: Job? = null
        private var visit: ReadingVisit? = null
        private val returned = MutableStateFlow<ReadingVisit?>(null)
        val returnedVisit = returned.asStateFlow()

        internal fun onClosing(
            bookId: Long,
            finished: Boolean,
        ): () -> Unit {
            val closing = visit
            return {
                if (visit == closing) {
                    returned.value = closing?.takeIf { it.bookId == bookId && !finished }
                    visit = null
                }
            }
        }

        fun acknowledgeReturn() {
            returned.value = null
        }

        private val completion = MutableStateFlow<Long?>(null)
        val pendingCompletion = completion.asStateFlow()

        var completionVisitStart: Long? = null
            private set

        fun acknowledgeCompletion() {
            completion.value = null
            completionVisitStart = null
        }

        internal fun completed(bookId: Long) {
            completionVisitStart = visit?.takeIf { it.bookId == bookId }?.startedAt?.toEpochMilli()
            completion.value = bookId
        }

        /** Returns only an eligible Continue book when the global startup option is enabled. */
        suspend fun startupBook(): Long? =
            if (settings.preferences.first().openLastBook) books.observeContinueReading().first()?.id else null

        fun open(bookId: Long) = launch(bookId, null)

        /** A file another app handed to Deft opens even when its book is ignored, which stays ignored. */
        fun openFromOtherApp(bookId: Long) = launch(bookId, null, allowIgnored = true)

        fun openAt(
            bookId: Long,
            locatorJson: String,
        ) = launch(bookId, locatorJson)

        private fun launch(
            bookId: Long,
            locatorJson: String?,
            allowIgnored: Boolean = false,
        ) {
            require(bookId > 0)
            returned.value = null
            visit = ReadingVisit(bookId, Instant.now())
            pendingLaunch?.cancel()
            pendingLaunch =
                scope.launch {
                    val fixed =
                        books
                            .getBook(bookId)
                            ?.book
                            ?.format
                            ?.layout == LayoutKind.FIXED
                    context.startActivity(
                        Intent(
                            context,
                            if (fixed) FixedReaderActivity::class.java else ReaderActivity::class.java,
                        ).putExtra(
                            BOOK_ID,
                            bookId,
                        ).putExtra(LOCATOR, locatorJson)
                            .putExtra(ALLOW_IGNORED, allowIgnored)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
        }

        internal companion object {
            const val BOOK_ID = "bookId"
            const val LOCATOR = "initialLocator"
            const val ALLOW_IGNORED = "allowIgnored"
        }
    }
