package com.kmab.deft.library.scanner

import androidx.room.withTransaction
import com.kmab.deft.core.common.SystemTimeSource
import com.kmab.deft.core.common.TimeSource
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.BookAuthorEntity
import com.kmab.deft.core.database.entity.BookContributorEntity
import com.kmab.deft.core.database.entity.BookIdentifierEntity
import com.kmab.deft.core.database.entity.BookmarkEntity
import com.kmab.deft.core.database.model.BookDetails
import com.kmab.deft.core.database.toJson
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.BookSort
import com.kmab.deft.core.model.FixedPreferences
import com.kmab.deft.core.model.ReaderPreferences
import com.kmab.deft.core.model.ReadingPosition
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.withLock
import org.json.JSONException
import org.json.JSONObject
import javax.inject.Inject

// One book boundary keeps reading history and explicit forgetting consistent with scans.
@Suppress("TooManyFunctions")
class BookRepository
    @Inject
    constructor(
        private val db: AppDatabase,
        private val coordination: ScanCoordination = ScanCoordination(),
        private val time: TimeSource = SystemTimeSource,
        private val derivedFiles: DerivedBookFiles = DerivedBookFiles.None,
    ) {
        fun observeBooks(
            includeMissing: Boolean,
            formats: Set<BookFormat>,
            sort: BookSort,
            reverseSort: Boolean = false,
        ) = db.bookDao().observeList(includeMissing, formats, sort, reverseSort)

        private fun observeBookRecord(id: Long) =
            combine(
                db.bookDao().observeById(id),
                db.bookDao().observeAuthorNames(id),
                db.bookFileDao().observeForBook(id),
                db.matchingDao().observeMatch(id),
            ) { book, names, files, match ->
                book?.let {
                    BookDetails(it, names.joinToString(", "), files, match, authorCredits = names)
                }
            }

        fun observeBook(id: Long) =
            combine(
                observeBookRecord(id),
                db.metadataDao().observeIdentifiers(id),
                db.metadataDao().observeContributors(id),
            ) { details, identifiers, contributors ->
                details?.copy(
                    identifiers = identifiers,
                    contributors = contributors,
                )
            }

        suspend fun editAuthorCredits(
            id: Long,
            names: List<String>?,
        ) {
            db.withTransaction {
                db.matchingDao().clearAuthorOverrides(id)
                if (names != null) {
                    val links =
                        names
                            .map { name -> db.authorDao().getOrCreate(name) to name }
                            .distinctBy { it.first }
                            .mapIndexed {
                                position,
                                (authorId, name),
                                ->
                                BookAuthorEntity(id, authorId, position, true, name)
                            }
                    db.organizationDao().putAuthorLinks(links)
                    db.matchingDao().hideExtractedAuthors(id, true)
                }
            }
        }

        suspend fun editIdentifier(
            old: BookIdentifierEntity?,
            updated: BookIdentifierEntity?,
        ) = db.metadataDao().editIdentifier(old, updated)

        suspend fun editContributor(
            old: BookContributorEntity?,
            updated: BookContributorEntity?,
        ) {
            when {
                updated == null && old != null -> db.metadataDao().removeContributor(old)
                updated != null && old == null -> db.metadataDao().appendContributor(updated)
                updated != null -> db.metadataDao().insertContributor(updated)
            }
        }

        suspend fun getBook(id: Long): BookDetails? =
            db.withTransaction {
                db.bookDao().getById(id)?.let { book ->
                    val authors = db.bookDao().getAuthorNames(id)
                    BookDetails(
                        book,
                        authors.joinToString(", "),
                        db.bookFileDao().getForBook(id),
                        db.matchingDao().getMatch(id),
                        db.metadataDao().identifiers(id),
                        db.metadataDao().contributors(id),
                        authors,
                    )
                }
            }

        suspend fun openingScroll(
            id: Long,
            defaults: ReaderPreferences,
        ): Boolean? =
            db.withTransaction {
                val book = requireNotNull(db.bookDao().getById(id))
                val json = book.readerPrefsJson?.let(::JSONObject) ?: JSONObject()
                val existing = json.opt("scroll") as? Boolean
                if (existing != null || book.lastOpenedAt != null) return@withTransaction existing
                defaults.reflowDefaults[book.format]?.also {
                    db.bookDao().saveReaderPreferences(id, json.put("scroll", it).toString())
                }
            }

        suspend fun setBookScroll(
            id: Long,
            scroll: Boolean,
        ) {
            db.withTransaction {
                val book = requireNotNull(db.bookDao().getById(id))
                val json = book.readerPrefsJson?.let(::JSONObject) ?: JSONObject()
                db.bookDao().saveReaderPreferences(id, json.put("scroll", scroll).toString())
            }
        }

        suspend fun saveTxtOptions(
            id: Long,
            options: com.kmab.deft.core.model.TxtOptions,
        ) {
            db.withTransaction {
                val book = requireNotNull(db.bookDao().getById(id))
                require(book.format == BookFormat.TXT)
                db.bookDao().saveReaderPreferences(id, options.toJson(book.readerPrefsJson))
            }
        }

        fun observeIgnoredBooks() = db.bookDao().observeIgnored()

        fun observeContinueReading() = db.bookDao().observeContinueReading()

        suspend fun savePosition(
            id: Long,
            position: ReadingPosition,
        ) {
            validatePosition(position)
            db.bookDao().savePosition(id, position.locatorJson, position.totalProgression, time.now())
        }

        suspend fun recordOpened(id: Long) = db.bookDao().recordOpened(id, time.now())

        suspend fun setIgnored(
            id: Long,
            ignored: Boolean,
        ) = db.bookDao().setIgnored(id, ignored)

        /**
         * The caller confirms forgetting. Source files are deliberately never opened or removed here; only the
         * private files Deft derived from the book go, once its history is gone.
         */
        suspend fun forget(id: Long) {
            coordination.mutex.withLock {
                val book =
                    db.withTransaction {
                        db.bookDao().getById(id).also { db.bookDao().forget(id) }
                    }
                if (book != null) derivedFiles.remove(book)
            }
        }

        fun observeBookmarks(id: Long) = db.bookmarkDao().observeForBook(id)

        suspend fun addBookmark(
            id: Long,
            position: ReadingPosition,
            label: String,
        ): Long {
            validatePosition(position)
            return db.withTransaction {
                requireNotNull(db.bookDao().getById(id)) { "This book is no longer in Deft." }
                val result =
                    db.bookmarkDao().insert(
                        BookmarkEntity(
                            bookId = id,
                            locator = position.locatorJson,
                            totalProgression = position.totalProgression,
                            label = bookmarkLabel(label),
                            createdAt = time.now(),
                        ),
                    )
                if (result != -1L) result else requireNotNull(db.bookmarkDao().findId(id, position.locatorJson))
            }
        }

        suspend fun setFixedPreferences(
            id: Long,
            value: FixedPreferences,
        ) = db.bookDao().saveReaderPreferences(id, value.toJson().toString())

        suspend fun toggleBookmark(
            id: Long,
            position: ReadingPosition,
            label: String,
        ): Boolean =
            db.withTransaction {
                val existing = db.bookmarkDao().findId(id, position.locatorJson)
                if (existing == null) addBookmark(id, position, label) else removeBookmark(existing)
                existing == null
            }

        suspend fun renameBookmark(
            id: Long,
            label: String,
        ) = db.bookmarkDao().rename(id, bookmarkLabel(label))

        suspend fun removeBookmark(id: Long) = db.bookmarkDao().remove(id)

        private fun bookmarkLabel(label: String) = label.trim().take(MAX_LABEL_LENGTH).ifBlank { "bookmark" }

        private fun validatePosition(position: ReadingPosition) {
            require(position.totalProgression.isFinite() && position.totalProgression in 0.0..1.0) {
                "Reading progress must be between 0 and 1."
            }
            require(position.locatorJson.length <= MAX_LOCATOR_LENGTH) { "Reading location is too large." }
            val valid =
                try {
                    JSONObject(position.locatorJson).optString("href").isNotBlank()
                } catch (
                    _: JSONException,
                ) {
                    false
                }
            require(valid) { "Reading location is invalid." }
        }

        private companion object {
            const val MAX_LABEL_LENGTH = 240
            const val MAX_LOCATOR_LENGTH = 65_536
        }
    }
