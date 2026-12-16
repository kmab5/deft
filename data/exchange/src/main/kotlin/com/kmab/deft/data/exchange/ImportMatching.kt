package com.kmab.deft.data.exchange

import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.database.entity.ReadThroughEntity
import com.kmab.deft.core.model.sortTitle
import java.time.Instant
import java.util.Locale

internal const val HASH_PREFIX = 8

internal data class ImportTarget(
    val id: Long,
    val hash: String,
    val title: String,
    val format: String,
    val authors: String,
    val edition: String?,
    val isbns: Set<String>,
    val rating: Double?,
    val favorite: Boolean,
    val review: String?,
    val reads: List<ReadThroughEntity>,
    val ratingOverride: Double?,
) {
    val label get() =
        listOf(title, authors, format, hash.take(HASH_PREFIX))
            .filter(String::isNotBlank)
            .joinToString(" · ")
}

internal data class ImportRow(
    val source: ImportBook,
    val candidates: List<ImportTarget>,
    val match: String,
    val exact: Boolean,
) {
    val canCreate: Boolean get() =
        source.hash != null && source.format != null && candidates.none { it.hash == source.hash }
}

internal data class ImportDecision(
    val id: Long?,
    val useIncoming: Boolean = false,
)

internal data class ImportPreview(
    val file: ReadingImportFile,
    val library: List<ImportTarget>,
    val rows: List<ImportRow>,
) {
    fun duplicateTargets(choices: Map<Int, ImportDecision>): Boolean {
        val targets = choices.map { (index, choice) -> choice.id?.toString() ?: rows[index].source.hash }
        return targets.distinct().size != targets.size
    }

    val defaults: Map<Int, ImportDecision> =
        buildMap {
            val matches = rows.map { it.candidates.singleOrNull()?.id }.groupingBy { it }.eachCount()
            rows.forEachIndexed { index, row ->
                val id = row.candidates.singleOrNull()?.id
                if (row.exact && id != null && matches[id] == 1) put(index, ImportDecision(id))
            }
        }
}

internal class ImportIndex(
    val library: List<ImportTarget>,
) {
    private val hashes = library.groupBy { it.hash }
    private val editions = library.filter { it.edition != null }.groupBy { it.edition }
    private val isbns = library.flatMap { book -> book.isbns.map { it to book } }.groupBy({ it.first }, { it.second })
    private val titles = library.groupBy { it.title.key() }

    fun match(book: ImportBook): ImportRow {
        val hash = hashes[book.hash].orEmpty()
        if (hash.isNotEmpty()) return ImportRow(book, hash, "File hash", true)
        val exact =
            (
                editions[book.edition].orEmpty() +
                    book.isbns.flatMap {
                        isbns[isbnKey(it)].orEmpty()
                    }
            ).distinctBy { it.id }
        return if (exact.isEmpty()) titleSuggestions(book) else ImportRow(book, exact, "Edition identifier", true)
    }

    private fun titleSuggestions(book: ImportBook): ImportRow {
        val candidates = titles[book.title.key()].orEmpty()
        val authors = book.authors.joinToString(", ").key()
        return ImportRow(
            book,
            candidates.sortedByDescending {
                authors.isNotEmpty() && it.authors.key() == authors
            },
            "Title suggestion",
            false,
        )
    }
}

private fun String.key() = trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

/** Match only checksum-valid ISBNs. Canonical ISBN-13 also matches its ISBN-10 spelling. */
@Suppress("MagicNumber")
internal fun isbnKey(raw: String?): String? {
    val digits = raw.orEmpty().trim().removeSurrounding("=\"", "\"")
    val value = digits.replace("-", "").replace(" ", "").uppercase(Locale.ROOT)
    val prefix =
        when {
            value.matches(Regex("[0-9]{9}[0-9X]")) -> {
                val sum = value.mapIndexed { i, c -> (10 - i) * (c.digitToIntOrNull() ?: 10) }.sum()
                ("978" + value.take(9)).takeIf { sum % 11 == 0 }
            }
            value.matches(Regex("97[89][0-9]{10}")) -> value.dropLast(1)
            else -> null
        } ?: return null
    val weighted = prefix.mapIndexed { i, c -> c.digitToInt() * if (i % 2 == 0) 1 else 3 }.sum()
    val canonical = prefix + ((10 - weighted % 10) % 10)
    return canonical.takeIf { value.length == 10 || value == canonical }
}

@Suppress("MagicNumber")
internal suspend fun AppDatabase.importLibrary(): List<ImportTarget> {
    val authors = trackingDao().statsAuthors().groupBy({ it.bookId }, { it.name })
    val reads = trackingDao().statsReadThroughs().groupBy { it.bookId }
    val sql =
        """
        SELECT b.id, b.contentHash, COALESCE(b.titleOverride,b.title), b.format, m.editionId,
               b.isbn10,b.isbn13,m.isbn10,m.isbn13,b.rating,b.favorite,b.review,b.ratingOverride
        FROM books b LEFT JOIN edition_matches m ON b.id=m.bookId WHERE b.ignored=0
        ORDER BY b.sortTitle COLLATE NOCASE,b.id
        """.trimIndent()
    return openHelper.readableDatabase.query(sql).use { c ->
        buildList {
            while (c.moveToNext()) {
                val id = c.getLong(0)
                add(
                    ImportTarget(
                        id,
                        c.getString(1),
                        c.getString(2),
                        c.getString(3),
                        authors[id].orEmpty().joinToString(", "),
                        c.getString(4),
                        (5..8).mapNotNull { isbnKey(c.getString(it)) }.toSet(),
                        if (c.isNull(9)) null else c.getDouble(9),
                        c.getInt(10) != 0,
                        c.getString(11),
                        reads[id].orEmpty(),
                        if (c.isNull(12)) null else c.getDouble(12),
                    ),
                )
            }
        }
    }
}

internal suspend fun AppDatabase.addUnavailable(
    source: ImportBook,
    now: Instant,
): ImportTarget {
    val hash = requireNotNull(source.hash)
    val format = requireNotNull(source.format)
    val books = bookDao()
    require(books.findByHash(hash) == null) { "This file is already in the library. Preview it again." }
    val book =
        BookEntity(
            contentHash = hash,
            format = format,
            title = source.title,
            sortTitle = sortTitle(source.title),
            isbn13 = source.isbns.firstNotNullOfOrNull(::isbnKey),
            addedAt = now,
        )
    val id = books.insert(book)
    authorDao().setBookAuthors(id, source.authors.filter(String::isNotBlank))
    return ImportTarget(
        id = id,
        hash = hash,
        title = source.title,
        format = format.name,
        authors = source.authors.joinToString(", "),
        edition = null,
        isbns = source.isbns,
        rating = null,
        favorite = false,
        review = null,
        reads = emptyList(),
        ratingOverride = null,
    )
}
