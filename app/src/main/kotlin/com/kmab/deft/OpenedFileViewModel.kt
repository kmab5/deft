package com.kmab.deft

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kmab.deft.library.scanner.OpenedBookImporter
import com.kmab.deft.library.scanner.OpenedBookResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

internal sealed interface OpenedFileState {
    data object Idle : OpenedFileState

    /** [name] is null until the provider has described the file. */
    data class Opening(
        val name: String?,
    ) : OpenedFileState

    data class Finished(
        val result: OpenedBookResult,
    ) : OpenedFileState
}

/** Imports outlive rotation here; the activity only starts them and shows their outcome. */
@HiltViewModel
internal class OpenedFileViewModel
    @Inject
    constructor(
        private val importer: OpenedBookImporter,
    ) : ViewModel() {
        private val mutable = MutableStateFlow<OpenedFileState>(OpenedFileState.Idle)
        val state = mutable.asStateFlow()
        private var job: Job? = null

        /** A newer request replaces one still opening: the reader asked for the latest file. */
        fun open(request: OpenedFileRequest) {
            job?.cancel()
            mutable.value = OpenedFileState.Opening(null)
            job =
                viewModelScope.launch {
                    val result =
                        importer.open(request.uri.toString(), request.mimeType) { name ->
                            mutable.value = OpenedFileState.Opening(name)
                        }
                    mutable.value = OpenedFileState.Finished(result)
                }
        }

        fun handled(state: OpenedFileState) {
            mutable.compareAndSet(state, OpenedFileState.Idle)
        }
    }
