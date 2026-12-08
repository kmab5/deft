package com.kmab.deft.feature.reader

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kmab.deft.core.database.model.BookDetails
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.format.fixed.FixedDocument
import com.kmab.deft.format.fixed.PageSource
import com.kmab.deft.format.fixed.PasswordRequiredException
import com.kmab.deft.format.fixed.ProtectedDocumentException
import com.kmab.deft.library.scanner.BookRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

internal sealed interface FixedOpen {
    data object Loading : FixedOpen

    data class Password(
        val rejected: Boolean,
    ) : FixedOpen

    data class Failed(
        val message: String,
    ) : FixedOpen

    data class Open(
        val title: String,
        val format: BookFormat,
        val source: PageSource,
    ) : FixedOpen
}

@HiltViewModel
internal class FixedDocumentModel
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val books: BookRepository,
        private val handle: SavedStateHandle,
    ) : ViewModel() {
        val bookId = requireNotNull(handle.get<Long>(ReaderLauncher.BOOK_ID))
        private val allowIgnored = handle.get<Boolean>(ReaderLauncher.ALLOW_IGNORED) == true
        private val mutable = MutableStateFlow<FixedOpen>(FixedOpen.Loading)
        val state = mutable.asStateFlow()

        val launchLocator: String? get() =
            if (handle.get<Boolean>("handledJump") == true) null else handle[ReaderLauncher.LOCATOR]

        fun markJumpHandled() {
            handle["handledJump"] = true
        }

        init {
            open(null)
        }

        fun open(password: String?) {
            mutable.value = FixedOpen.Loading
            viewModelScope.launch {
                var candidate: PageSource? = null
                try {
                    val details = books.getBook(bookId) ?: throw IOException("This book is no longer in Deft.")
                    val unavailable =
                        when {
                            details.book.ignored && !allowIgnored ->
                                "Restore this book in Library settings before reading."
                            details.book.drmProtected -> "This book is protected."
                            else -> null
                        }
                    if (unavailable != null) throw IOException(unavailable)
                    withContext(Dispatchers.IO) { candidate = openAvailable(details, password) }
                    mutable.value =
                        FixedOpen.Open(
                            details.book.titleOverride ?: details.book.title,
                            details.book.format,
                            requireNotNull(candidate),
                        )
                    candidate = null
                } catch (_: PasswordRequiredException) {
                    mutable.value = FixedOpen.Password(password != null)
                } catch (_: ProtectedDocumentException) {
                    mutable.value = FixedOpen.Failed("This book is protected.")
                } catch (error: IOException) {
                    mutable.value = FixedOpen.Failed(error.message ?: "This document could not be opened.")
                } finally {
                    candidate?.releaseOffMain()
                }
            }
        }

        // Keep password/protection responses distinct while trying other copies after ordinary I/O errors.
        @Suppress("ThrowsCount")
        private fun openAvailable(
            details: BookDetails,
            password: String?,
        ): PageSource {
            var failure: IOException? = null
            for (file in details.files.filterNot { it.missing }) {
                try {
                    return FixedDocument.open(context, Uri.parse(file.uri), details.book.format, password)
                } catch (error: PasswordRequiredException) {
                    throw error
                } catch (error: ProtectedDocumentException) {
                    throw error
                } catch (error: IOException) {
                    failure = error
                } catch (error: SecurityException) {
                    failure = IOException("Reconnect this book’s library folder and try again.", error)
                }
            }
            throw failure ?: IOException("This book is missing. Reconnect its library folder and scan again.")
        }

        override fun onCleared() {
            (state.value as? FixedOpen.Open)?.source?.releaseOffMain()
        }
    }

// Native render and close serialize. Cleanup must outlive the Activity without blocking a Back gesture.
private fun PageSource.releaseOffMain() {
    CoroutineScope(Dispatchers.IO).launch {
        try {
            close()
        } catch (_: IOException) {
            android.util.Log.w("DeftReader", "Document handle could not be released cleanly.")
        }
    }
}
