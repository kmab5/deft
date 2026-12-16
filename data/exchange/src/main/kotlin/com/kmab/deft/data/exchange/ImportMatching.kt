package com.kmab.deft.data.exchange

import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.database.entity.ReadThroughEntity
import com.kmab.deft.core.model.canonicalIsbn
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
    val identifiers: List<ProfileIdentifier> = emptyList(),
    val authorCreditsHidden: Boolean = false,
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
    val confirmedLinks: Set<ProfileCredit> = emptySet(),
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
    private val keys = library.associate { it.id to identifierKeys(it.identifiers, it.edition, it.isbns) }
    private val byKey =
        library
            .flatMap { book ->
                keys.getValue(book.id).map { it to book }
            }.groupBy({ it.first }, { it.second })
    private val titles = library.groupBy { it.title.key() }

    fun match(book: ImportBook): ImportRow {
        val incoming = identifierKeys(book.identifiers, book.edition, book.isbns)
        val file = hashes[book.hash].orEmpty()
        val editions = incoming.filter { it.scope == "edition" }
        val signals = (listOf(file) + editions.map { byKey[it].orEmpty() }).filter { it.isNotEmpty() }
        val consistent = signals.firstOrNull().orEmpty().filter { book -> signals.all { book in it } }
        val strong = consistent.ifEmpty { signals.flatten().distinctBy { it.id } }
        if (strong.isEmpty()) {
            val suggestions = incoming.flatMap { byKey[it].orEmpty() }.distinctBy { it.id }
            return if (suggestions.isEmpty()) {
                titleSuggestions(
                    book,
                )
            } else {
                ImportRow(book, suggestions, "Work or serial suggestion", false)
            }
        }
        val conflicts =
            consistent.isEmpty() ||
                strong.all { candidate ->
                    val local = keys.getValue(candidate.id)
                    editions.any { id ->
                        id !in local && local.any(id::sameType)
                    }
                }
        val reason =
            when {
                conflicts -> "Conflicting edition identifiers"
                strong.size > 1 -> "Shared edition identifier"
                file.isNotEmpty() -> "File hash"
                else -> "Edition identifier"
            }
        return ImportRow(book, strong, reason, !conflicts && strong.size == 1)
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

internal fun identifierKeys(
    ids: List<ProfileIdentifier>,
    edition: String?,
    isbns: Set<String>,
) = buildSet {
    ids.mapNotNullTo(this) { it.matchKey() }
    edition
        ?.let { ProfileIdentifier("openlibrary", "edition", "edition", it) }
        ?.takeIf(ids::admitsLegacy)
        ?.matchKey()
        ?.let(::add)
    isbns.filter(ids::admitsIsbn).mapNotNull(::isbnKey).forEach {
        add(ProfileIdentifier("isbn", "isbn", "edition", it))
    }
}

private fun String.key() = trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

/** Match only checksum-valid ISBNs. Canonical ISBN-13 also matches its ISBN-10 spelling. */
internal fun isbnKey(raw: String?): String? = canonicalIsbn(raw)

@Suppress("MagicNumber")
internal suspend fun AppDatabase.importLibrary(): List<ImportTarget> {
    val authors = trackingDao().statsAuthors().groupBy({ it.bookId }, { it.name })
    val ids = metadataDao().allIdentifiers().groupBy { it.bookId }
    val reads = trackingDao().statsReadThroughs().groupBy { it.bookId }
    val sql =
        """
        SELECT b.id, b.contentHash, COALESCE(b.titleOverride,b.title), b.format, m.editionId,
               b.isbn10,b.isbn13,m.isbn10,m.isbn13,b.rating,b.favorite,b.review,b.ratingOverride,
               m.workId,b.hideExtractedAuthors
        FROM books b LEFT JOIN edition_matches m ON b.id=m.bookId WHERE b.ignored=0
        ORDER BY b.sortTitle COLLATE NOCASE,b.id
        """.trimIndent()
    return openHelper.readableDatabase.query(sql).use { c ->
        buildList {
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val identifiers = ids[id].orEmpty().map { it.portableIdentifier() }.toMutableList()
                val edition =
                    c.getString(4)?.takeIf {
                        identifiers.admitsLegacy(ProfileIdentifier("openlibrary", "edition", "edition", it))
                    }
                val isbnColumns = if (edition == null) 5..6 else 5..8
                val isbns = isbnColumns.mapNotNull { isbnKey(c.getString(it)) }.filter(identifiers::admitsIsbn)
                c.getString(13)?.takeIf { edition != null && it.isNotBlank() }?.let {
                    identifiers += ProfileIdentifier("openlibrary", "work", "work", it)
                }
                add(
                    ImportTarget(
                        id,
                        c.getString(1),
                        c.getString(2),
                        c.getString(3),
                        authors[id].orEmpty().joinToString(", "),
                        edition,
                        isbns.toSet(),
                        if (c.isNull(9)) null else c.getDouble(9),
                        c.getInt(10) != 0,
                        c.getString(11),
                        reads[id].orEmpty(),
                        if (c.isNull(12)) null else c.getDouble(12),
                        identifiers,
                        c.getInt(14) != 0,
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
