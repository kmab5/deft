package com.kmab.deft.data.exchange

import com.kmab.deft.core.model.BookState
import com.kmab.deft.core.model.ReadThrough
import com.kmab.deft.core.model.ReadThroughOutcome
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

internal object CatalogCsv {
    private const val HEADER =
        "Book Id,Title,Author,Author l-f,Additional Authors,ISBN,ISBN13,My Rating,Average Rating,Publisher,Binding," +
            "Number of Pages,Year Published,Original Publication Year,Date Read,Date Added," +
            "Bookshelves,Bookshelves with positions," +
            "Exclusive Shelf,My Review,Spoiler,Private Notes,Read Count,Owned Copies"
    private const val HARDCOVER_HEADER =
        "Title,Author,Status,Privacy,Hardcover Book ID,Hardcover Edition ID,ISBN 10,ISBN 13,ASIN,Media," +
            "Country Code,Language Code,Binding,Pages,Duration in Seconds,Publish Date,Publisher,Genres,Moods," +
            "Tags,Content Warnings,Lists,Date Added,Date Started,Date Finished,Rating,Review," +
            "Review Contains Spoilers," +
            "Sponsored Review,Review Date,Review URL,Review Media URL,Private Notes,Owned,Compilation"
    private val hardcoverColumns = HARDCOVER_HEADER.split(',')
    private const val YEAR_DIGITS = 4
    private val date = DateTimeFormatter.ofPattern("yyyy/MM/dd", Locale.ROOT)
    private val separators = Regex("[^\\p{L}\\p{N}]+")
    private val isbn = Regex("[0-9]{9}[0-9X]|[0-9]{13}")

    fun write(
        snapshot: ExportSnapshot,
        unmatched: Boolean = false,
        reviews: Boolean = false,
        categories: Boolean = true,
        format: ExportFormat = ExportFormat.Goodreads,
    ): String =
        buildString {
            val (header, fields) =
                when (format) {
                    ExportFormat.Goodreads, ExportFormat.StoryGraph -> HEADER to CsvBook::goodreads
                    ExportFormat.Hardcover -> HARDCOVER_HEADER to CsvBook::hardcover
                    ExportFormat.Profile -> error("Reading Profile requires the JSON writer.")
                }
            append(header).append("\r\n")
            val shelves = if (categories) categoryShelves(snapshot.categories) else emptyMap()
            snapshot.books.filter { it.hasEditionIdentifier || unmatched }.forEach { book ->
                val row = CsvBook(book, snapshot.zone, shelves[book.id].orEmpty(), reviews, format)
                val values = fields(row)
                append(values.joinToString(",") { escape(it?.toString().orEmpty()) }).append("\r\n")
            }
        }

    private class CsvBook(
        private val book: ExportBook,
        private val zone: ZoneId,
        categoryNames: List<String>,
        includeReview: Boolean,
        private val format: ExportFormat,
    ) {
        private val shelves = categoryNames.filter(String::isNotBlank).distinct().joinToString(", ")
        private val review = book.review.takeIf { includeReview }
        private val finished = book.reads.filter { it.outcome == ReadThroughOutcome.FINISHED }
        private val last = finished.maxByOrNull { it.endedAt ?: Instant.MIN }
        private val end = last?.endedAt?.atZone(last.zone())
        private val added = book.addedAt.atZone(zone)
        private val isbn10 =
            (
                identifier("isbn", "isbn10", "edition") ?: book.exchangeEdition?.let { it.isbn10 }
                    ?: book.localIsbn10.takeIf { book.exchangeEdition == null }
            )?.takeIf(book.identifiers::admitsIsbn)?.takeIf(isbn::matches)
        private val isbn13 =
            (
                identifier("isbn", "isbn13", "edition") ?: book.exchangeEdition?.let { it.isbn13 }
                    ?: book.localIsbn13.takeIf { book.exchangeEdition == null }
            )?.takeIf(book.identifiers::admitsIsbn)?.takeIf(isbn::matches)

        private fun identifier(
            provider: String,
            kind: String,
            scope: String,
        ): String? =
            book.identifiers
                .filter { it.provider == provider && it.kind == kind && it.scope == scope }
                .singleOrNull()
                ?.value

        private val names: List<String>
            get() {
                val catalog = format.name.lowercase(Locale.ROOT)
                val credits = book.credits.filter { it.role == "author" }
                if (credits.any { catalog in it.platformNames }) {
                    return credits.map {
                        it.platformNames[catalog]
                            ?: it.name
                    }
                }
                return book.exchangeEdition
                    ?.authors
                    .orEmpty()
                    .takeIf { format != ExportFormat.Goodreads && it.isNotEmpty() }
                    ?: book.authors
            }

        private val shelf =
            when (book.state) {
                BookState.FINISHED -> "read"
                BookState.READING, BookState.PAUSED -> "currently-reading"
                BookState.NOT_STARTED -> "to-read"
                BookState.ABANDONED -> "did-not-finish"
            }

        fun goodreads(): List<Any?> =
            listOf(
                identifier("goodreads", "book", "edition"),
                if (format == ExportFormat.StoryGraph) catalogTitle else book.title,
                names.firstOrNull() ?: if (format == ExportFormat.StoryGraph) "Unknown author" else "",
                book.firstAuthorSortName.takeIf { names.firstOrNull() == book.authors.firstOrNull() },
                names.drop(1).joinToString(", "),
                isbn10,
                isbn13,
                if (format == ExportFormat.StoryGraph) book.rating ?: 0 else book.rating?.roundToInt() ?: 0,
                "",
                book.publisher,
                book.format,
                book.pages,
                book.year?.take(YEAR_DIGITS)?.toIntOrNull(),
                "",
                end?.format(date),
                added.format(date),
                shelves,
                "",
                shelf,
                review,
                "",
                "",
                finished.size,
                "",
            )

        private val catalogTitle get() = book.exchangeEdition?.title?.takeIf(String::isNotBlank) ?: book.title

        fun hardcover(): List<Any?> {
            val status =
                when (book.state) {
                    BookState.FINISHED -> "Read"
                    BookState.READING, BookState.PAUSED -> "Currently Reading"
                    BookState.NOT_STARTED -> "Want To Read"
                    BookState.ABANDONED -> "Did Not Finish"
                }
            val completed = finished.filter { it.endedAt != null }.sortedBy { it.startedAt }
            val current = book.reads.maxByOrNull { it.id }?.takeIf { it.outcome != ReadThroughOutcome.FINISHED }
            val attempts = completed + listOfNotNull(current)
            val started =
                attempts.joinToString(", ") {
                    it.startedAt
                        .atZone(it.zone())
                        .toLocalDate()
                        .toString()
                }
            val ended = completed.mapNotNull { it.endedAt?.atZone(it.zone())?.toLocalDate() }.joinToString(", ")
            val published = book.year?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
            val values =
                mapOf(
                    "Title" to catalogTitle,
                    "Author" to names.joinToString(", "),
                    "Hardcover Book ID" to identifier("hardcover", "book", "work"),
                    "Hardcover Edition ID" to identifier("hardcover", "edition", "edition"),
                    "ASIN" to identifier("amazon", "asin", "edition"),
                    "Status" to status,
                    "Privacy" to "Private",
                    "ISBN 10" to isbn10,
                    "ISBN 13" to isbn13,
                    "Media" to "Ebook",
                    "Pages" to book.pages,
                    "Publish Date" to published,
                    "Publisher" to book.publisher,
                    "Tags" to shelves,
                    "Date Added" to added.toLocalDate(),
                    "Date Started" to started,
                    "Date Finished" to ended,
                    "Rating" to book.rating,
                    "Review" to review,
                )
            return hardcoverColumns.map(values::get)
        }

        private fun ReadThrough.zone() = endZoneOffsetSeconds?.let(ZoneOffset::ofTotalSeconds) ?: zone
    }

    private fun categoryShelves(categories: List<ExportCategory>): Map<Long, List<String>> =
        categories
            .flatMap { category ->
                val slug =
                    category.name
                        .lowercase(Locale.ROOT)
                        .replace(separators, "-")
                        .trim('-')
                category.positions.keys.map { id -> id to slug }
            }.groupBy({ it.first }, { it.second })

    private fun escape(value: String): String =
        if (value.any { it in ",\"\r\n" }) "\"" + value.replace("\"", "\"\"") + "\"" else value
}
