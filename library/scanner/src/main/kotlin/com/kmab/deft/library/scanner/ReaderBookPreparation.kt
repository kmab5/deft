package com.kmab.deft.library.scanner

import android.os.Handler
import android.os.Looper
import com.kmab.deft.core.database.model.BookDetails
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import javax.inject.Inject
import javax.inject.Singleton

/** Keep the tapped book pinned while Android moves from Book details into the reader. */
@Singleton
class ReaderBookPreparation
    @Inject
    constructor(
        private val preparation: BookPreparation,
    ) {
        private data class Pending(
            val bookId: Long,
            val hash: String,
            val options: String?,
            val lease: PreparedBook,
        )

        val preparing get() = preparation.preparing

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private var pending: Pending? = null

        // Leaving details cancels its navigation callback. Finish the explicit conversion for the next open.
        suspend fun prepare(book: BookDetails) = scope.async { prepareHandoff(book) }.await()

        private suspend fun prepareHandoff(book: BookDetails) {
            val lease = preparation.acquire(book)
            val next = Pending(book.book.id, book.book.contentHash, book.book.readerPrefsJson, lease)
            synchronized(this) {
                pending?.lease?.close()
                pending = next
            }
            Handler(Looper.getMainLooper()).postDelayed({
                synchronized(this) {
                    if (pending === next) {
                        pending = null
                        lease.close()
                    }
                }
            }, HANDOFF_TIMEOUT_MS)
        }

        suspend fun open(book: BookDetails): PreparedBook {
            val held =
                synchronized(this) {
                    pending
                        ?.takeIf {
                            it.bookId == book.book.id && it.hash == book.book.contentHash &&
                                it.options == book.book.readerPrefsJson
                        }?.also { pending = null }
                }
            return held?.lease ?: preparation.acquire(book)
        }

        private companion object {
            const val HANDOFF_TIMEOUT_MS = 30_000L
        }
    }
