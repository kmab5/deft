package com.kmab.deft.data.matching

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.room.withTransaction
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.BookAuthorEntity
import com.kmab.deft.core.database.entity.EditionMatchEntity
import com.kmab.deft.core.database.entity.MatchingQueueEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

private const val QUEUE_INSERT_SIZE = 500
private const val ISBN_BATCH_SIZE = 8
private const val MAX_IMAGE_EDGE = 8192
private const val MAX_PREVIEW_EDGE = 1600
private const val JPEG_QUALITY = 90

internal const val UNCHECKED = "Unchecked"
internal const val REVIEW = "Pending review"
internal const val MATCHED = "Matched"
internal const val NONE = "No match"
internal const val FAILED = "Lookup failed"

internal data class MatchingBook(
    val entry: MatchingQueueEntity,
    val local: Lookup,
    val authors: List<String>,
    val match: EditionMatchEntity?,
    val originalTitle: String,
    val originalAuthors: List<String>,
    val originalCover: String?,
    val titleOverridden: Boolean,
    val authorsOverridden: Boolean,
    val coverOverridden: Boolean,
    val ignored: Boolean,
)

@Suppress("TooManyFunctions") // One transaction boundary owns queue state and explicit edition changes.
internal class MatchingRepository(
    private val db: AppDatabase,
    private val provider: EditionProvider,
    private val context: Context,
) {
    @Inject
    constructor(
        db: AppDatabase,
        provider: OpenLibrary,
        @ApplicationContext context: Context,
    ) :
        this(db, provider as EditionProvider, context)

    private val dao = db.matchingDao()
    private val prefs = context.getSharedPreferences("open-library", Context.MODE_PRIVATE)
    val consented: Boolean get() = prefs.getBoolean("allowed", false)

    val unmatchedOnly: Boolean get() = prefs.getBoolean("remaining", false)

    fun consent(value: Boolean) {
        prefs.edit().putBoolean("allowed", value).apply()
    }

    val books =
        dao
            .observeQueue()
            .map { rows ->
                rows.groupBy { it.entry.bookId }.values.map { group ->
                    val first = group.first()
                    val overridden = first.hideExtractedAuthors || group.any { it.authorOverridden == true }
                    val original = group.filter { it.authorOverridden == false }.mapNotNull { it.author }
                    val authors =
                        if (overridden) {
                            group
                                .filter {
                                    it.authorOverridden == true
                                }.mapNotNull { it.author }
                        } else {
                            original
                        }
                    MatchingBook(
                        first.entry,
                        Lookup(first.title, authors.firstOrNull(), isbn(first.isbn13, first.isbn10)),
                        authors,
                        first.match,
                        first.originalTitle,
                        original,
                        first.originalCover,
                        first.titleOverridden,
                        overridden,
                        first.coverOverridden,
                        first.ignored,
                    )
                }
            }.flowOn(Dispatchers.Default)

    private fun isbn(vararg values: String?): String? =
        values
            .filterNotNull()
            .map { it.replace("-", "").filterNot(Char::isWhitespace).uppercase() }
            .firstOrNull { it.matches(Regex("(?:[0-9]{13}|[0-9]{9}[0-9X])")) }

    suspend fun prepare(ids: List<Long>) =
        db.withTransaction {
            // Every lookup ends in review, so new rows never carry the retired automatic flag.
            ids.distinct().chunked(QUEUE_INSERT_SIZE).forEach { chunk -> dao.enqueue(chunk, false) }
        }

    suspend fun prepareCatalog(unmatchedOnly: Boolean): List<Long> =
        db
            .withTransaction {
                dao.catalogIds(unmatchedOnly).also { ids ->
                    prepare(ids)
                    dao.retryUnmatched()
                    if (!unmatchedOnly) dao.recheckMatches()
                }
            }.also { prefs.edit().putBoolean("remaining", unmatchedOnly).apply() }

    suspend fun retrySelection(ids: List<Long>) =
        db.withTransaction { ids.distinct().chunked(QUEUE_INSERT_SIZE).forEach { dao.resetForLookup(it) } }

    suspend fun removeFromQueue(ids: List<Long>) =
        db.withTransaction { ids.distinct().chunked(QUEUE_INSERT_SIZE).forEach { dao.remove(it) } }

    suspend fun recheck(id: Long) {
        dao.entry(id)?.let { dao.queue(it.copy(status = UNCHECKED, automatic = false)) }
    }

    suspend fun run(
        ids: List<Long>,
        progress: (Int, Int) -> Unit = { _, _ -> },
    ): String? =
        try {
            runQueue(ids, progress)
        } catch (failure: IOException) {
            lookupError(failure)
        }

    private suspend fun runQueue(
        ids: List<Long>,
        progress: (Int, Int) -> Unit,
    ): String? {
        check(consented)
        val selection = ids.toSet()
        val remaining = unmatchedOnly
        val pending =
            books.first().filter {
                it.inScope(selection, remaining) && it.entry.status in setOf(UNCHECKED, FAILED)
            }
        var checked = 0
        var failed = 0
        var lastFailure: String? = null
        val done: (IOException?) -> Unit = { failure ->
            if (failure != null) {
                failed++
                lastFailure = lookupError(failure)
            }
            progress(++checked, pending.size)
        }
        progress(0, pending.size)
        pending.firstOrNull()?.let { lookup(it, done) }
        pending.drop(1).chunked(ISBN_BATCH_SIZE).forEach { group ->
            val (numbered, unnumbered) = group.partition { it.local.isbn != null }
            if (numbered.size > 1) batch(numbered, done) else numbered.forEach { lookup(it, done) }
            unnumbered.forEach { lookup(it, done) }
        }
        return when (failed) {
            0 -> null
            1 -> "1 lookup failed. $lastFailure"
            else -> "$failed lookups failed. Retry them from the queue."
        }
    }

    private suspend fun batch(
        group: List<MatchingBook>,
        done: (IOException?) -> Unit,
    ) {
        check(consented)
        val result =
            try {
                provider.isbns(group.mapNotNull { it.local.isbn }.distinct())
            } catch (failure: IOException) {
                if (failure.pausesQueue()) {
                    dao.markFailed(group.map { it.entry.bookId })
                    throw failure
                }
                null
            }
        if (result == null || !result.complete) {
            // An incomplete or malformed batch may hide a valid individual edition.
            group.forEach { lookup(it, done) }
        } else {
            db.withTransaction {
                group.forEach { book ->
                    val candidates = result.editions.filter { book.local.isbn in it.isbns }
                    finish(book, SearchResult(candidates, true))
                }
            }
            repeat(group.size) { done(null) }
        }
    }

    private suspend fun lookup(
        book: MatchingBook,
        done: (IOException?) -> Unit,
    ) {
        check(consented)
        val failure =
            try {
                finish(book, provider.search(book.local))
                null
            } catch (failure: IOException) {
                dao.markFailed(listOf(book.entry.bookId))
                if (failure.pausesQueue()) throw failure
                failure
            }
        done(failure)
    }

    private suspend fun finish(
        book: MatchingBook,
        result: SearchResult,
    ) {
        // Only the reader's confirmation saves an edition match. A unique exact hit is offered first.
        val suggested = result.editions.suggested(book.local)
        val editions = listOfNotNull(suggested) + result.editions.filter { it.id != suggested?.id }
        val status = if (editions.isEmpty()) NONE else REVIEW
        val candidates = JSONArray(editions.map { it.json() }).toString()
        db.withTransaction {
            if (dao.entry(book.entry.bookId) != null) {
                dao.queue(book.entry.copy(status = status, candidates = candidates, automatic = false))
            }
        }
    }

    suspend fun confirm(
        bookId: Long,
        editionId: String,
    ) = db.withTransaction {
        val row = requireNotNull(dao.entry(bookId))
        val edition = decodeCandidates(row.candidates).first { it.id == editionId }
        val localIsbn = db.bookDao().getById(bookId)?.let { isbn(it.isbn13, it.isbn10) }
        val (isbn10, isbn13) = edition.identifiers(localIsbn)
        dao.save(
            EditionMatchEntity(
                bookId,
                edition.id,
                edition.work,
                edition.title,
                JSONArray(edition.authors).toString(),
                isbn10,
                isbn13,
                edition.year,
                edition.cover,
            ),
        )
        dao.queue(row.copy(status = MATCHED))
    }

    suspend fun skip(id: Long) {
        dao.entry(id)?.let {
            dao.queue(
                it.copy(
                    status =
                        if (dao.getMatch(id) ==
                            null
                        ) {
                            NONE
                        } else {
                            MATCHED
                        },
                    candidates = "[]",
                ),
            )
        }
    }

    suspend fun apply(
        id: Long,
        title: Boolean,
        authors: Boolean,
    ) = db.withTransaction {
        val match = requireNotNull(dao.getMatch(id))
        if (title) {
            dao.changeTitle(
                id,
                match.canonicalTitle,
                com.kmab.deft.core.model
                    .sortTitle(match.canonicalTitle),
            )
        }
        if (authors) {
            val names = JSONArray(match.canonicalAuthors).strings()
            require(names.isNotEmpty())
            val links =
                names.map { db.authorDao().getOrCreate(it) to it }.distinctBy { it.first }.mapIndexed {
                    position,
                    (author, credit),
                    ->
                    BookAuthorEntity(id, author, position, true, credit)
                }
            dao.clearAuthorOverrides(id)
            db.organizationDao().putAuthorLinks(links)
        }
    }

    suspend fun restoreOriginal(
        id: Long,
        title: Boolean,
        authors: Boolean,
        cover: Boolean,
    ) {
        val oldCover =
            db.withTransaction {
                val book = requireNotNull(db.bookDao().getById(id))
                if (title) {
                    dao.changeTitle(
                        id,
                        null,
                        com.kmab.deft.core.model
                            .sortTitle(book.title),
                    )
                }
                if (authors) dao.clearAuthorOverrides(id)
                if (cover) dao.changeCover(id, null)
                book.coverOverridePath.takeIf { cover }
            }
        cleanReplacedCover(oldCover)
    }

    private suspend fun cleanReplacedCover(path: String?) {
        if (path == null) return
        val file = File(path)
        val owned =
            file.parentFile == File(context.filesDir, "covers") &&
                Regex("matched-[0-9a-f-]{36}\\.jpg").matches(file.name)
        if (owned && !dao.usesCover(path)) withContext(Dispatchers.IO) { file.delete() }
    }

    suspend fun preview(cover: Long): Bitmap {
        check(consented)
        val bytes = provider.cover(cover)
        return withContext(Dispatchers.Default) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            require(bounds.outWidth in 1..MAX_IMAGE_EDGE && bounds.outHeight in 1..MAX_IMAGE_EDGE)
            val edge = maxOf(bounds.outWidth, bounds.outHeight)
            val sample =
                BitmapFactory.Options().apply {
                    while (edge / inSampleSize.coerceAtLeast(1) > MAX_PREVIEW_EDGE) {
                        inSampleSize = inSampleSize.coerceAtLeast(1) * 2
                    }
                }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, sample) ?: throw IOException("Invalid cover image")
        }
    }

    suspend fun useCover(
        id: Long,
        coverId: Long,
        image: Bitmap,
    ) = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "covers").apply { mkdirs() }
        val file = File(dir, "matched-" + UUID.randomUUID() + ".jpg")
        var stored = false
        try {
            file.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it)) }
            val oldCover =
                db.withTransaction {
                    require(dao.getMatch(id)?.coverId == coverId)
                    val previous = db.bookDao().getById(id)?.coverOverridePath
                    dao.changeCover(id, file.absolutePath)
                    previous
                }
            stored = true
            cleanReplacedCover(oldCover)
        } finally {
            if (!stored) file.delete()
        }
    }
}

internal fun lookupError(failure: IOException): String =
    when (failure) {
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.NoRouteToHostException ->
            "Offline or unable to connect to Open Library. Check your connection and retry."
        is java.net.SocketTimeoutException -> "Open Library took too long to respond. Retry the lookup."
        else -> failure.localizedMessage ?: "Open Library is unavailable. Try again later."
    }

internal fun MatchingBook.inScope(
    selection: Set<Long>,
    remaining: Boolean,
): Boolean {
    if (selection.isNotEmpty()) return entry.bookId in selection
    val pending = entry.status == FAILED || entry.status == UNCHECKED
    return !ignored && !(remaining && pending && match != null)
}

private fun IOException.pausesQueue() =
    this is java.net.UnknownHostException || this is java.net.ConnectException ||
        this is java.net.NoRouteToHostException || this is ProviderPause
