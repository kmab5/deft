package com.kmab.deft.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.database.model.BookListItem
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.BookSort
import kotlinx.coroutines.flow.Flow
import java.time.Instant

private const val AUTHOR_DISPLAY = """
 COALESCE((SELECT group_concat(name, ', ') FROM (
    SELECT COALESCE(ba.creditName, a.name) AS name FROM book_authors ba JOIN authors a ON a.id = ba.authorId
    WHERE ba.bookId = b.id AND ba.overridden = MAX(b.hideExtractedAuthors,
        (SELECT COALESCE(MAX(overridden), 0) FROM book_authors WHERE bookId = b.id))
    ORDER BY ba.position, a.id)), '')
"""

private const val AUTHOR_SEARCH_NAMES = """
 COALESCE((SELECT group_concat(names.name, char(10)) FROM book_authors ba
 JOIN authors credit ON credit.id = ba.authorId
 JOIN (
    SELECT COALESCE(identityId, id) AS identity, name FROM authors
    UNION SELECT COALESCE(a.identityId, a.id), x.aliasNormalizedName FROM author_aliases x
        JOIN authors a ON a.id = x.authorId
    UNION SELECT authorId, name FROM author_catalog_names
    UNION SELECT COALESCE(a.identityId, a.id), c.creditName FROM book_authors c JOIN authors a ON a.id = c.authorId
        JOIN books source ON source.id = c.bookId
        WHERE c.creditName IS NOT NULL AND c.overridden = MAX(source.hideExtractedAuthors,
            (SELECT COALESCE(MAX(overridden), 0) FROM book_authors WHERE bookId = source.id))
 ) names ON names.identity = COALESCE(credit.identityId, credit.id)
 WHERE ba.bookId = b.id AND ba.overridden = MAX(b.hideExtractedAuthors,
    (SELECT COALESCE(MAX(overridden), 0) FROM book_authors WHERE bookId = b.id))), '')
"""

@Dao
// Book metadata, library visibility, and reading position share one stable identity.
@Suppress("TooManyFunctions")
abstract class BookDao {
    @Query("SELECT * FROM books WHERE contentHash = :hash")
    abstract suspend fun findByHash(hash: String): BookEntity?

    @Query(
        "SELECT id FROM books WHERE format IN ('PDF','CBZ','DJVU') " +
            "AND pageCount IS NULL AND drmProtected = 0 " +
            "AND (metadataError IS NULL OR (format = 'PDF' AND metadataError = 'Could not open PDF'))",
    )
    abstract suspend fun fixedBooksWithoutMetadata(): List<Long>

    @Query("SELECT DISTINCT bookId FROM book_authors WHERE overridden = 0 AND creditName IS NULL")
    abstract suspend fun booksMissingFileCredits(): List<Long>

    @Query(
        "SELECT id FROM books WHERE format IN (:formats) " +
            "AND (converterMetadataVersion IS NULL OR converterMetadataVersion != :version)",
    )
    abstract suspend fun booksNeedingConverterMetadata(
        formats: Set<BookFormat>,
        version: Int,
    ): List<Long>

    @Insert abstract suspend fun insert(book: BookEntity): Long

    @Update abstract suspend fun update(book: BookEntity)

    @Query("SELECT * FROM books WHERE id = :id")
    abstract suspend fun getById(id: Long): BookEntity?

    @Query("SELECT * FROM books WHERE id = :id")
    abstract fun observeById(id: Long): Flow<BookEntity?>

    @Query(
        "UPDATE books SET currentLocator = :locator, totalProgression = :progression, " +
            "lastReadAt = MAX(COALESCE(lastReadAt, :at), :at) WHERE id = :id",
    )
    abstract suspend fun savePosition(
        id: Long,
        locator: String,
        progression: Double,
        at: Instant,
    )

    // Keep open order stable when the wall clock moves backward or two opens share a millisecond.
    @Query(
        "UPDATE books SET lastOpenedAt = " +
            "MAX(:at, COALESCE((SELECT MAX(lastOpenedAt) + 1 FROM books), :at)) WHERE id = :id",
    )
    abstract suspend fun recordOpened(
        id: Long,
        at: Instant,
    )

    @Query("UPDATE books SET readerPrefsJson = :json WHERE id = :id")
    abstract suspend fun saveReaderPreferences(
        id: Long,
        json: String,
    )

    @Query("UPDATE books SET ignored = :ignored WHERE id = :id")
    abstract suspend fun setIgnored(
        id: Long,
        ignored: Boolean,
    )

    @Query("DELETE FROM books WHERE id = :id")
    abstract suspend fun forget(id: Long)

    @Query(
        """
 SELECT b.id, COALESCE(b.titleOverride, b.title) AS title, b.sortTitle,
 $AUTHOR_DISPLAY AS authorsDisplay,
 $AUTHOR_SEARCH_NAMES AS authorSearchNames,
 b.format, COALESCE(b.coverOverridePath, b.coverPath) AS coverPath, b.addedAt, b.lastReadAt, b.totalProgression,
 COALESCE((SELECT a.sortName FROM book_authors ba JOIN authors a ON a.id = ba.authorId WHERE ba.bookId = b.id AND ba.overridden = MAX(b.hideExtractedAuthors, (SELECT COALESCE(MAX(overridden), 0) FROM book_authors WHERE bookId = b.id)) ORDER BY ba.position, a.id LIMIT 1), '') AS authorSortName,
 COALESCE((SELECT f.displayPath FROM book_files f WHERE f.bookId = b.id ORDER BY f.missing, f.displayPath COLLATE NOCASE, f.id LIMIT 1), '') AS fileLocation,
 NOT EXISTS (SELECT 1 FROM book_files f WHERE f.bookId = b.id AND f.missing = 0) AS missing, b.drmProtected
 FROM books b  WHERE b.ignored = 1 ORDER BY b.sortTitle COLLATE NOCASE, b.id
    """,
    )
    abstract fun observeIgnored(): Flow<List<BookListItem>>

    @Query(
        """
 SELECT b.id, COALESCE(b.titleOverride, b.title) AS title, b.sortTitle,
 $AUTHOR_DISPLAY AS authorsDisplay,
 $AUTHOR_SEARCH_NAMES AS authorSearchNames,
 b.format, COALESCE(b.coverOverridePath, b.coverPath) AS coverPath, b.addedAt, b.lastReadAt, b.totalProgression,
 COALESCE((SELECT a.sortName FROM book_authors ba JOIN authors a ON a.id = ba.authorId WHERE ba.bookId = b.id AND ba.overridden = MAX(b.hideExtractedAuthors, (SELECT COALESCE(MAX(overridden), 0) FROM book_authors WHERE bookId = b.id)) ORDER BY ba.position, a.id LIMIT 1), '') AS authorSortName,
 COALESCE((SELECT f.displayPath FROM book_files f WHERE f.bookId = b.id ORDER BY f.missing, f.displayPath COLLATE NOCASE, f.id LIMIT 1), '') AS fileLocation,
 NOT EXISTS (SELECT 1 FROM book_files f WHERE f.bookId = b.id AND f.missing = 0) AS missing, b.drmProtected
 FROM books b  WHERE b.ignored = 0 AND b.drmProtected = 0
      AND b.currentLocator IS NOT NULL AND b.lastOpenedAt IS NOT NULL
      AND EXISTS (SELECT 1 FROM book_files f WHERE f.bookId = b.id AND f.missing = 0)
      ORDER BY b.lastOpenedAt DESC, b.id DESC LIMIT 1
    """,
    )
    abstract fun observeContinueReading(): Flow<BookListItem?>

    @Query(
        """
      SELECT COALESCE(ba.creditName, a.name) AS name FROM book_authors ba JOIN authors a ON a.id = ba.authorId
      WHERE ba.bookId = :id AND ba.overridden =
        MAX((SELECT hideExtractedAuthors FROM books WHERE id = :id), (SELECT COALESCE(MAX(overridden), 0) FROM book_authors WHERE bookId = :id))
      ORDER BY ba.position, a.id
    """,
    )
    abstract fun observeAuthorNames(id: Long): Flow<List<String>>

    @Query(
        """
      SELECT COALESCE(ba.creditName, a.name) AS name FROM book_authors ba JOIN authors a ON a.id = ba.authorId
      WHERE ba.bookId = :id AND ba.overridden =
        MAX((SELECT hideExtractedAuthors FROM books WHERE id = :id), (SELECT COALESCE(MAX(overridden), 0) FROM book_authors WHERE bookId = :id))
      ORDER BY ba.position, a.id
    """,
    )
    abstract suspend fun getAuthorNames(id: Long): List<String>

    @Query("SELECT NOT EXISTS (SELECT 1 FROM book_files WHERE bookId = :bookId AND missing = 0)")
    abstract suspend fun isMissing(bookId: Long): Boolean

    fun observeList(
        includeMissing: Boolean,
        formats: Set<BookFormat>,
        sort: BookSort,
        reverseSort: Boolean = false,
    ): Flow<List<BookListItem>> =
        observeFiltered(includeMissing, formats.toList(), formats.isEmpty(), sort.name, reverseSort)

    @Query(
        """
 SELECT b.id, COALESCE(b.titleOverride, b.title) AS title, b.sortTitle,
 $AUTHOR_DISPLAY AS authorsDisplay,
 $AUTHOR_SEARCH_NAMES AS authorSearchNames,
 b.format, COALESCE(b.coverOverridePath, b.coverPath) AS coverPath, b.addedAt, b.lastReadAt, b.totalProgression,
 COALESCE((SELECT a.sortName FROM book_authors ba JOIN authors a ON a.id = ba.authorId WHERE ba.bookId = b.id AND ba.overridden = MAX(b.hideExtractedAuthors, (SELECT COALESCE(MAX(overridden), 0) FROM book_authors WHERE bookId = b.id)) ORDER BY ba.position, a.id LIMIT 1), '') AS authorSortName,
 COALESCE((SELECT f.displayPath FROM book_files f WHERE f.bookId = b.id ORDER BY f.missing, f.displayPath COLLATE NOCASE, f.id LIMIT 1), '') AS fileLocation,
 NOT EXISTS (SELECT 1 FROM book_files f WHERE f.bookId = b.id AND f.missing = 0) AS missing, b.drmProtected
 FROM books b WHERE b.ignored = 0 AND (:allFormats OR b.format IN (:formats))
 AND (:includeMissing OR EXISTS (SELECT 1 FROM book_files f WHERE f.bookId = b.id AND f.missing = 0))
 ORDER BY CASE WHEN :sort = 'LAST_READ' AND b.lastReadAt IS NULL THEN 1 ELSE 0 END,
 CASE WHEN :sort = 'LAST_READ' AND NOT :reverseSort THEN b.lastReadAt END DESC,
 CASE WHEN :sort = 'LAST_READ' AND :reverseSort THEN b.lastReadAt END ASC,
 CASE WHEN :sort = 'DATE_ADDED' AND NOT :reverseSort THEN b.addedAt END DESC,
 CASE WHEN :sort = 'DATE_ADDED' AND :reverseSort THEN b.addedAt END ASC,
 CASE WHEN :sort = 'AUTHOR' AND NOT :reverseSort THEN (SELECT a.sortName FROM book_authors ba JOIN authors a ON a.id = ba.authorId WHERE ba.bookId = b.id AND ba.overridden = MAX(b.hideExtractedAuthors, (SELECT COALESCE(MAX(overridden), 0) FROM book_authors WHERE bookId = b.id)) ORDER BY ba.position, a.id LIMIT 1) END COLLATE NOCASE ASC,
 CASE WHEN :sort = 'AUTHOR' AND :reverseSort THEN (SELECT a.sortName FROM book_authors ba JOIN authors a ON a.id = ba.authorId WHERE ba.bookId = b.id AND ba.overridden = MAX(b.hideExtractedAuthors, (SELECT COALESCE(MAX(overridden), 0) FROM book_authors WHERE bookId = b.id)) ORDER BY ba.position, a.id LIMIT 1) END COLLATE NOCASE DESC,
 CASE WHEN :sort = 'FILE_LOCATION' AND NOT :reverseSort THEN fileLocation END COLLATE NOCASE ASC,
 CASE WHEN :sort = 'FILE_LOCATION' AND :reverseSort THEN fileLocation END COLLATE NOCASE DESC,
 CASE WHEN :sort = 'TITLE' AND :reverseSort THEN b.sortTitle END COLLATE NOCASE DESC,
 b.sortTitle COLLATE NOCASE ASC, b.id ASC
 """,
    )
    protected abstract fun observeFiltered(
        includeMissing: Boolean,
        formats: List<BookFormat>,
        allFormats: Boolean,
        sort: String,
        reverseSort: Boolean,
    ): Flow<List<BookListItem>>
}
