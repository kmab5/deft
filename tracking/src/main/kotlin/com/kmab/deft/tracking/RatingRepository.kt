package com.kmab.deft.tracking

import androidx.room.withTransaction
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.model.BookAssessment
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RatingRepository
    @Inject
    constructor(
        private val database: AppDatabase,
    ) {
        suspend fun rateReadThrough(
            bookId: Long,
            id: Long,
            value: Double?,
        ) = database.withTransaction {
            BookAssessment(rating = value)
            val dao = database.trackingDao()
            val attempt = requireNotNull(dao.readThrough(id))
            require(attempt.bookId == bookId)
            dao.updateReadThrough(attempt.copy(rating = value))
            dao.refreshRating(bookId)
        }

        suspend fun setBookRating(
            bookId: Long,
            value: Double?,
        ) = database.withTransaction {
            BookAssessment(rating = value)
            val dao = database.trackingDao()
            dao.setRatingOverride(bookId, value)
            dao.refreshRating(bookId)
        }

        suspend fun update(
            bookId: Long,
            assessment: BookAssessment,
        ) = update(bookId) { assessment }

        suspend fun update(
            bookId: Long,
            transform: (BookAssessment) -> BookAssessment,
        ) = database.withTransaction {
            val book = requireNotNull(database.bookDao().getById(bookId)) { "Book no longer exists." }
            val assessment = transform(book.assessment())
            val dao = database.trackingDao()
            if (assessment.rating != book.rating) dao.setRatingOverride(bookId, assessment.rating)
            dao.updateAssessment(
                bookId,
                assessment.rating,
                assessment.favorite,
                assessment.review?.takeIf { it.isNotBlank() },
            )
            dao.refreshRating(bookId)
        }
    }
