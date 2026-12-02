package com.kmab.deft.core.database.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Upsert
import com.kmab.deft.core.database.entity.EditionMatchEntity
import com.kmab.deft.core.database.entity.MatchingQueueEntity
import kotlinx.coroutines.flow.Flow

data class MatchingBookRow(
    @Embedded val entry: MatchingQueueEntity,
    val title: String,
    val isbn10: String?,
    val isbn13: String?,
    val author: String?,
    @Relation(parentColumn = "bookId", entityColumn = "bookId")
    val match: EditionMatchEntity?,
)

@Dao
interface MatchingDao {
    @Query("SELECT * FROM edition_matches WHERE bookId = :bookId")
    suspend fun getMatch(bookId: Long): EditionMatchEntity?

    @Upsert suspend fun save(match: EditionMatchEntity)

    @Query(
        """
        INSERT OR IGNORE INTO matching_queue (bookId, status, candidates, automatic)
        SELECT b.id, CASE WHEN m.bookId IS NULL THEN 'Unchecked' ELSE 'Matched' END, '[]', :automatic
        FROM books b LEFT JOIN edition_matches m ON m.bookId = b.id WHERE b.id IN (:ids)
        """,
    )
    suspend fun enqueue(
        ids: List<Long>,
        automatic: Boolean,
    )

    @Query("UPDATE matching_queue SET automatic = 0 WHERE bookId = :id AND automatic = 1")
    suspend fun requireReview(id: Long)

    @Upsert suspend fun queue(entry: MatchingQueueEntity)

    @Transaction
    @Query(
        """
        SELECT q.*, COALESCE(b.titleOverride, b.title) AS title, b.isbn10, b.isbn13, a.name AS author
        FROM matching_queue q JOIN books b ON b.id = q.bookId
        LEFT JOIN book_authors ba ON ba.bookId = b.id AND ba.overridden =
            (SELECT MAX(overridden) FROM book_authors WHERE bookId = b.id)
        LEFT JOIN authors a ON a.id = ba.authorId
        ORDER BY q.bookId, ba.position, a.id
        """,
    )
    fun observeQueue(): Flow<List<MatchingBookRow>>

    @Query("SELECT * FROM matching_queue WHERE bookId = :id")
    suspend fun entry(id: Long): MatchingQueueEntity?

    @Query("UPDATE books SET titleOverride = :title, sortTitle = :sortTitle WHERE id = :id")
    suspend fun changeTitle(
        id: Long,
        title: String,
        sortTitle: String,
    )

    @Query("UPDATE books SET coverOverridePath = :path WHERE id = :id")
    suspend fun changeCover(
        id: Long,
        path: String,
    )

    @Query("DELETE FROM book_authors WHERE bookId = :id AND overridden = 1")
    suspend fun clearAuthorOverrides(id: Long)
}
