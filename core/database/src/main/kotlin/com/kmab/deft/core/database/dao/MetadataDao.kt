package com.kmab.deft.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.kmab.deft.core.database.entity.BookContributorEntity
import com.kmab.deft.core.database.entity.BookIdentifierEntity
import com.kmab.deft.core.model.ExtractedCredit
import kotlinx.coroutines.flow.Flow

@Dao
@Suppress("TooManyFunctions") // Ordered credits and identifiers share the book metadata transaction boundary.
abstract class MetadataDao {
    @Query("SELECT * FROM book_identifiers ORDER BY bookId, provider, kind, scope, value")
    abstract suspend fun allIdentifiers(): List<BookIdentifierEntity>

    @Query("SELECT * FROM book_contributors ORDER BY bookId, position")
    abstract suspend fun allContributors(): List<BookContributorEntity>

    @Query(IDENTIFIERS)
    abstract suspend fun identifiers(bookId: Long): List<BookIdentifierEntity>

    @Query(CONTRIBUTORS)
    abstract suspend fun contributors(bookId: Long): List<BookContributorEntity>

    @Query(IDENTIFIERS)
    abstract fun observeIdentifiers(bookId: Long): Flow<List<BookIdentifierEntity>>

    @Query(CONTRIBUTORS)
    abstract fun observeContributors(bookId: Long): Flow<List<BookContributorEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertIdentifier(row: BookIdentifierEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun putContributor(row: BookContributorEntity)

    @Query("SELECT id FROM books WHERE format = 'EPUB' AND epubCreditsIndexed = 0 AND metadataError IS NULL")
    abstract suspend fun pendingEpubCredits(): List<Long>

    @Query("SELECT (epubCreditsIndexed = 0 AND contributorsEdited = 0) FROM books WHERE id = :bookId")
    protected abstract suspend fun shouldSeedContributors(bookId: Long): Boolean

    @Query("UPDATE books SET epubCreditsIndexed = 1 WHERE id = :bookId")
    protected abstract suspend fun markCreditsIndexed(bookId: Long)

    @Query("UPDATE books SET contributorsEdited = 1 WHERE id = :bookId")
    protected abstract suspend fun markContributorsEdited(bookId: Long)

    @Transaction
    open suspend fun indexEpubCredits(
        bookId: Long,
        credits: List<ExtractedCredit>,
    ) {
        if (shouldSeedContributors(bookId)) {
            credits.forEachIndexed { position, credit ->
                putContributor(BookContributorEntity(bookId, position, credit.role, credit.name))
            }
        }
        markCreditsIndexed(bookId)
    }

    @Transaction
    open suspend fun insertContributor(row: BookContributorEntity) {
        putContributor(row)
        markContributorsEdited(row.bookId)
    }

    @Delete
    abstract suspend fun removeIdentifier(row: BookIdentifierEntity)

    @Delete
    protected abstract suspend fun deleteContributor(row: BookContributorEntity)

    @Transaction
    open suspend fun removeContributor(row: BookContributorEntity) {
        deleteContributor(row)
        markContributorsEdited(row.bookId)
    }

    @Transaction
    open suspend fun editIdentifier(
        old: BookIdentifierEntity?,
        updated: BookIdentifierEntity?,
    ) {
        old?.let { removeIdentifier(it) }
        updated?.let { insertIdentifier(it) }
    }

    @Transaction
    open suspend fun appendContributor(row: BookContributorEntity) {
        val position = (contributors(row.bookId).lastOrNull()?.position ?: -1) + 1
        insertContributor(row.copy(position = position))
    }

    private companion object {
        const val IDENTIFIERS =
            "SELECT * FROM book_identifiers WHERE bookId = :bookId ORDER BY provider, kind, scope, value"
        const val CONTRIBUTORS = "SELECT * FROM book_contributors WHERE bookId = :bookId ORDER BY position"
    }
}
