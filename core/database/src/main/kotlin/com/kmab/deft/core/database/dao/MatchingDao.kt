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
    val originalTitle: String,
    val ignored: Boolean,
    val titleOverridden: Boolean,
    val originalCover: String?,
    val coverOverridden: Boolean,
    val authorOverridden: Boolean?,
    val hideExtractedAuthors: Boolean,
    val isbn10: String?,
    val isbn13: String?,
    val author: String?,
    @Relation(parentColumn = "bookId", entityColumn = "bookId")
    val match: EditionMatchEntity?,
)

@Dao
@Suppress("TooManyFunctions") // Queue transitions and saved editions share a transaction boundary.
interface MatchingDao {
    @Query("DELETE FROM edition_matches WHERE bookId = :id")
    suspend fun clearMatch(id: Long)

    @Query("SELECT * FROM edition_matches")
    suspend fun matches(): List<EditionMatchEntity>

    @androidx.room.Insert
    suspend fun logImport(entry: com.kmab.deft.core.database.entity.ImportUndoEntity)

    @Query("SELECT * FROM import_undo ORDER BY id DESC")
    suspend fun importHistory(): List<com.kmab.deft.core.database.entity.ImportUndoEntity>

    @Query("DELETE FROM import_undo WHERE id = :id")
    suspend fun forgetImportUndo(id: Long)

    @Query("SELECT * FROM edition_matches WHERE bookId = :bookId")
    suspend fun getMatch(bookId: Long): EditionMatchEntity?

    @Query("SELECT * FROM edition_matches WHERE bookId = :bookId")
    fun observeMatch(bookId: Long): Flow<EditionMatchEntity?>

    @Query(
        """SELECT b.id FROM books b LEFT JOIN edition_matches m ON m.bookId = b.id
        WHERE b.ignored = 0 AND (:unmatchedOnly = 0 OR m.bookId IS NULL) ORDER BY b.id""",
    )
    suspend fun catalogIds(unmatchedOnly: Boolean): List<Long>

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

    @Query(
        """UPDATE matching_queue SET status = 'Unchecked' WHERE status = 'No match'
        AND bookId IN (SELECT id FROM books WHERE ignored = 0)
        AND bookId NOT IN (SELECT bookId FROM edition_matches)""",
    )
    suspend fun retryUnmatched()

    @Query(
        """UPDATE matching_queue SET status = 'Unchecked' WHERE status = 'Matched'
        AND bookId IN (SELECT id FROM books WHERE ignored = 0)""",
    )
    suspend fun recheckMatches()

    @Query("UPDATE matching_queue SET status = 'Unchecked' WHERE bookId IN (:ids)")
    suspend fun resetForLookup(ids: List<Long>)

    @Query("UPDATE matching_queue SET automatic = 0 WHERE bookId = :id AND automatic = 1")
    suspend fun requireReview(id: Long)

    @Query("DELETE FROM matching_queue WHERE bookId IN (:ids)")
    suspend fun remove(ids: List<Long>)

    @Query("UPDATE matching_queue SET status = 'Lookup failed' WHERE bookId IN (:ids)")
    suspend fun markFailed(ids: List<Long>)

    @Upsert suspend fun queue(entry: MatchingQueueEntity)

    @Transaction
    @Query(
        """
        SELECT q.*, COALESCE(b.titleOverride, b.title) AS title, b.title AS originalTitle, b.ignored,
               b.titleOverride IS NOT NULL AS titleOverridden, b.coverPath AS originalCover,
               b.coverOverridePath IS NOT NULL AS coverOverridden, ba.overridden AS authorOverridden, b.hideExtractedAuthors,
               b.isbn10, b.isbn13, COALESCE(ba.creditName, a.name) AS author
        FROM matching_queue q JOIN books b ON b.id = q.bookId
        LEFT JOIN book_authors ba ON ba.bookId = b.id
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
        title: String?,
        sortTitle: String,
    )

    @Query("UPDATE books SET coverOverridePath = :path WHERE id = :id")
    suspend fun changeCover(
        id: Long,
        path: String?,
    )

    @Query(
        """SELECT EXISTS(SELECT 1 FROM books WHERE coverPath = :path OR coverOverridePath = :path
            UNION ALL SELECT 1 FROM categories WHERE coverPath = :path)""",
    )
    suspend fun usesCover(path: String): Boolean

    @Query("DELETE FROM book_authors WHERE bookId = :id AND overridden = 1")
    suspend fun deleteOverrideLinks(id: Long)

    @Query("UPDATE books SET hideExtractedAuthors = :hidden WHERE id = :id")
    suspend fun hideExtractedAuthors(
        id: Long,
        hidden: Boolean,
    )

    @Transaction
    suspend fun clearAuthorOverrides(id: Long) {
        deleteOverrideLinks(id)
        hideExtractedAuthors(id, false)
    }
}
