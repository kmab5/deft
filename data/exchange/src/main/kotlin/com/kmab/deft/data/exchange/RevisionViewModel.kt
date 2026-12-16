package com.kmab.deft.data.exchange

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
internal class RevisionViewModel
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val repo: ProfileRevisionRepository,
    ) : ViewModel() {
        var editedName by mutableStateOf("")
            private set
        var originalName by mutableStateOf("")
            private set
        var review by mutableStateOf<RevisionReview?>(null)
            private set
        var selected by mutableStateOf(emptySet<RevisionChange>())
            private set
        var history by mutableStateOf(emptyList<UndoPreview>())
            private set
        var busy by mutableStateOf(false)
            private set
        var message by mutableStateOf("")
            private set

        private fun read(uri: Uri) =
            requireNotNull(context.contentResolver.openInputStream(uri)).use(ProfileRevision::read)

        fun preview(
            uri: Uri,
            baseline: Boolean,
        ) = work {
            val edited = review?.edited
            val result =
                withContext(Dispatchers.IO) {
                    if (baseline) repo.preview(read(uri), requireNotNull(edited)) else repo.preview(null, read(uri))
                }
            val name =
                withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver
                            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { if (it.moveToFirst()) it.getString(0) else null }
                    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Selected file"
                }
            if (baseline) {
                originalName = name
            } else {
                editedName = name
                originalName = ""
            }
            review = result
            selected = emptySet()
        }

        fun choose(
            changes: Collection<RevisionChange>,
            enabled: Boolean,
        ) {
            selected = if (enabled) selected + changes.filterNot { it.conflict } else selected - changes.toSet()
        }

        fun apply() =
            work {
                val count = selected.size
                repo.apply(requireNotNull(review), selected)
                review = null
                selected = emptySet()
                history = repo.undoPreview()
                message = "Applied $count changes."
            }

        fun loadHistory() = work { history = repo.undoPreview() }

        fun revert(ids: Set<Long>) =
            work {
                val (done, held) = repo.revert(ids)
                history = repo.undoPreview()
                review = null
                message = "Reverted $done changes. Held $held because the local value changed."
            }

        @Suppress("TooGenericExceptionCaught")
        private fun work(block: suspend () -> Unit) {
            if (busy) return
            busy = true
            message = ""
            viewModelScope.launch {
                try {
                    block()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    message = error.localizedMessage ?: "Could not process the profile."
                } finally {
                    busy = false
                }
            }
        }
    }
