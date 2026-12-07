package com.kmab.deft.library.scanner

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.workDataOf
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.datastore.ConversionSettingsRepository
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.MetadataException
import com.kmab.deft.core.model.TxtOptions
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first
import java.io.IOException
import javax.inject.Inject

class PreparationScheduler
    @Inject
    constructor(
        private val work: WorkManager,
        private val database: AppDatabase,
        private val settings: ConversionSettingsRepository,
    ) {
        suspend fun enqueue(bookId: Long) {
            if (!settings.preferences.first().prepareInBackground) return
            val book = database.bookDao().getById(bookId) ?: return
            val options = if (book.format == BookFormat.TXT) TxtOptions.fromJson(book.readerPrefsJson).variant else ""
            work
                .enqueueUniqueWork(
                    "prepare-book-$bookId-${book.converterMetadataVersion}-$options",
                    ExistingWorkPolicy.KEEP,
                    OneTimeWorkRequestBuilder<PreparationWorker>()
                        .setConstraints(
                            Constraints
                                .Builder()
                                .setRequiresCharging(true)
                                .setRequiresStorageNotLow(true)
                                .build(),
                        ).addTag("prepare-book-$bookId")
                        .setInputData(workDataOf(PreparationWorker.BOOK_ID to bookId))
                        .build(),
                ).await()
        }
    }

@HiltWorker
class PreparationWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted parameters: WorkerParameters,
        private val settings: ConversionSettingsRepository,
        private val books: BookRepository,
        private val preparation: BookPreparation,
    ) : CoroutineWorker(context, parameters) {
        override suspend fun doWork(): Result {
            val book =
                if (settings.preferences.first().prepareInBackground) {
                    books.getBook(
                        inputData.getLong(BOOK_ID, -1),
                    )
                } else {
                    null
                }
            if (book == null || book.book.drmProtected || book.book.ignored) return Result.success()
            return try {
                preparation.acquire(book, background = true).close()
                Result.success()
            } catch (_: PreparationSkipped) {
                Result.success()
            } catch (_: IOException) {
                Result.failure()
            } catch (_: MetadataException) {
                Result.failure()
            }
        }

        companion object {
            internal const val BOOK_ID = "bookId"
        }
    }
