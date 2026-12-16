package com.kmab.deft.data.exchange

import android.content.Context
import android.net.Uri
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

private const val MAX_ERROR_LENGTH = 200

@HiltViewModel
internal class ReadingImportViewModel
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val repository: ReadingImportRepository,
    ) : ViewModel() {
        var preview by mutableStateOf<ImportPreview?>(null)
            private set
        var decisions by mutableStateOf<Map<Int, ImportDecision>>(emptyMap())
            private set
        var standalone by mutableStateOf<Set<String>>(emptySet())
            private set
        var busy by mutableStateOf(false)
            private set
        var message by mutableStateOf<String?>(null)
            private set

        /** What the last applied import left out. Cleared when another file or import starts. */
        var skipped by mutableStateOf<List<ImportIssue>>(emptyList())
            private set

        fun chooseFile(uri: Uri) =
            work {
                val parsed =
                    requireNotNull(context.contentResolver.openInputStream(uri)) { "Could not open this file." }
                        .use(ReadingImportFile::parse)
                val next = repository.preview(parsed)
                withContext(Dispatchers.Main) {
                    preview = next
                    decisions = next.defaults
                    standalone = parsed.emptyCategories
                }
            }

        fun closePreview() {
            if (busy) return
            preview = null
            decisions = emptyMap()
            standalone = emptySet()
            message = null
        }

        fun select(
            index: Int,
            decision: ImportDecision?,
        ) {
            decisions = if (decision == null) decisions - index else decisions + (index to decision)
            message = null
        }

        fun selectCategory(
            name: String,
            checked: Boolean,
        ) {
            standalone = if (checked) standalone + name else standalone - name
        }

        fun selectExact(enabled: Boolean) {
            decisions = if (enabled) preview?.defaults.orEmpty() else emptyMap()
            standalone = if (enabled) preview?.file?.emptyCategories.orEmpty() else emptySet()
            message = null
        }

        fun apply(
            fields: Set<ImportField>,
            fileOrder: Boolean,
        ) {
            val source = preview ?: return
            val choices = decisions.toMap()
            val categories = standalone
            work {
                val result = repository.apply(source, choices, fields, fileOrder, categories)
                withContext(Dispatchers.Main) {
                    preview = null
                    decisions = emptyMap()
                    message = result.summary
                    skipped = result.skipped
                }
            }
        }

        @Suppress("TooGenericExceptionCaught") // A selected SAF provider, format decoder or transaction can fail.
        private fun work(block: suspend () -> Unit) {
            if (busy) return
            busy = true
            message = null
            skipped = emptyList()
            viewModelScope.launch {
                try {
                    withContext(Dispatchers.IO) { block() }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    message =
                        error.localizedMessage?.take(MAX_ERROR_LENGTH)
                            ?: "Could not import the file. Check its format and try again."
                } finally {
                    busy = false
                }
            }
        }
    }
