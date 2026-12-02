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

    fun consent(value: Boolean) {
        prefs.edit().putBoolean("allowed", value).apply()
    }

    val books =
        dao
            .observeQueue()
            .map { rows ->
                rows.groupBy { it.entry.bookId }.values.map { group ->
                    val first = group.first()
                    val authors = group.mapNotNull { it.author }
                    MatchingBook(
                        first.entry,
                        Lookup(first.title, authors.firstOrNull(), isbn(first.isbn13, first.isbn10)),
                        authors,
                        first.match,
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
            val singleId = ids.singleOrNull()
            ids.distinct().chunked(QUEUE_INSERT_SIZE).forEach { chunk -> dao.enqueue(chunk, ids.size > 1) }
            if (singleId != null) dao.requireReview(singleId)
        }

    suspend fun recheck(id: Long) {
        dao.entry(id)?.let { dao.queue(it.copy(status = UNCHECKED, automatic = false)) }
    }

    suspend fun run(ids: List<Long>): String? =
        try {
            runQueue(ids)
            null
        } catch (failure: IOException) {
            failure.localizedMessage ?: "Open Library is unavailable"
        }

    private suspend fun runQueue(ids: List<Long>) {
        check(consented)
        ids.singleOrNull()?.let { dao.requireReview(it) }
        val selection = ids.toSet()
        val pending =
            books.first().filter {
                (selection.isEmpty() || it.entry.bookId in selection) &&
                    it.entry.status in setOf(UNCHECKED, FAILED)
            }
        pending.firstOrNull()?.let { lookup(it) }
        pending.drop(1).chunked(ISBN_BATCH_SIZE).forEach { group ->
            val numbered = group.filter { it.local.isbn != null }
            if (numbered.size > 1) batch(numbered) else numbered.forEach { lookup(it) }
            group.filter { it.local.isbn == null }.forEach { lookup(it) }
        }
    }

    private suspend fun batch(group: List<MatchingBook>) {
        val result = attempt(group) { provider.isbns(group.mapNotNull { it.local.isbn }.distinct()) } ?: return
        if (!result.complete) {
            // A truncated batch can hide another selected ISBN. Resolve each query before classification.
            group.forEach { lookup(it) }
        } else {
            db.withTransaction {
                group.forEach { book ->
                    val candidates = result.editions.filter { book.local.isbn in it.isbns }
                    finish(book, SearchResult(candidates, true))
                }
            }
        }
    }

    private suspend fun lookup(book: MatchingBook) {
        val result = attempt(listOf(book)) { provider.search(book.local) } ?: return
        finish(book, result)
    }

    private suspend fun attempt(
        group: List<MatchingBook>,
        query: suspend () -> SearchResult,
    ): SearchResult? =
        try {
            check(consented)
            query()
        } catch (failure: IOException) {
            group.forEach { dao.queue(it.entry.copy(status = FAILED)) }
            throw failure
        }

    private suspend fun finish(
        book: MatchingBook,
        result: SearchResult,
    ) {
        val accepted = if (book.entry.automatic && book.match == null) result.automatic(book.local) else null
        val status = if (result.editions.isEmpty()) NONE else REVIEW
        val candidates = JSONArray(result.editions.map { it.json() }).toString()
        db.withTransaction {
            if (db.bookDao().getById(book.entry.bookId) != null) {
                dao.queue(book.entry.copy(status = status, candidates = candidates))
                accepted?.let { confirm(book.entry.bookId, it.id) }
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
                names.map { db.authorDao().getOrCreate(it) }.distinct().mapIndexed { position, author ->
                    BookAuthorEntity(id, author, position, true)
                }
            dao.clearAuthorOverrides(id)
            db.organizationDao().putAuthorLinks(links)
        }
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
            db.withTransaction {
                require(dao.getMatch(id)?.coverId == coverId)
                dao.changeCover(id, file.absolutePath)
            }
            stored = true
        } finally {
            if (!stored) file.delete()
        }
    }
}
