package com.kmab.deft.feature.book

import androidx.lifecycle.ViewModel
import com.kmab.deft.core.database.model.BookDetails
import com.kmab.deft.core.model.MetadataException
import com.kmab.deft.core.model.TxtOptions
import com.kmab.deft.format.convert.TxtConverter
import com.kmab.deft.library.scanner.BookRepository
import com.kmab.deft.library.scanner.DocumentTree
import com.kmab.deft.library.scanner.PreparationScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject

@HiltViewModel
internal class TxtPreparationViewModel
    @Inject
    constructor(
        private val documents: DocumentTree,
        private val books: BookRepository,
        private val scheduler: PreparationScheduler,
    ) : ViewModel() {
        suspend fun preview(
            details: BookDetails,
            options: TxtOptions,
        ): String? =
            withContext(Dispatchers.IO) {
                details.files.asSequence().filterNot { it.missing }.firstNotNullOfOrNull {
                    try {
                        documents.open(it.uri).use { input -> TxtConverter.preview(input, options) }
                    } catch (failure: MetadataException) {
                        failure.message
                    } catch (_: IOException) {
                        null
                    } catch (_: SecurityException) {
                        null
                    }
                }
            }

        suspend fun save(
            id: Long,
            options: TxtOptions,
        ) {
            books.saveTxtOptions(id, options)
            scheduler.enqueue(id)
        }
    }
