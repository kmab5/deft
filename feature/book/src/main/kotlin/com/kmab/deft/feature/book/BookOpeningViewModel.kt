package com.kmab.deft.feature.book

import androidx.lifecycle.ViewModel
import com.kmab.deft.core.database.model.BookDetails
import com.kmab.deft.library.scanner.ReaderBookPreparation
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

@HiltViewModel
internal class BookOpeningViewModel
    @Inject
    constructor(
        private val preparation: ReaderBookPreparation,
    ) : ViewModel() {
        val activeBooks get() = preparation.preparing
        val preparing = MutableStateFlow(false)

        suspend fun openWhenReady(
            book: BookDetails,
            lifecycle: () -> androidx.lifecycle.Lifecycle.State,
            open: (Long) -> Unit,
            report: (String) -> Unit,
        ) {
            if (preparing.value) return
            preparing.value = book.book.format.needsConversion
            try {
                if (preparing.value) preparation.prepare(book)
                if (lifecycle().isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) open(book.book.id)
            } catch (failure: java.io.IOException) {
                report(failure.localizedMessage ?: "This book could not be prepared.")
            } catch (failure: com.kmab.deft.core.model.MetadataException) {
                report(failure.message ?: "This file could not be read.")
            } finally {
                preparing.value = false
            }
        }
    }
