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
    private const val STORYGRAPH_HEADER =
        "Title,Authors,Contributors,ISBN/UID,Format,Read Status,Date Added,Last Date Read," +
            "Dates Read,Read Count,Moods,Pace,Character- or Plot-Driven?,Strong Character Development?," +
            "Loveable Characters?,Diverse Characters?,Flawed Characters?,Star Rating,Review,Content Warnings," +
            "Content Warning Description,Tags,Owned?"
    private const val HARDCOVER_HEADER =
        "Title,Author,Status,Privacy,Hardcover Book ID,Hardcover Edition ID,ISBN 10,ISBN 13,ASIN,Media," +
            "Country Code,Language Code,Binding,Pages,Duration in Seconds,Publish Date,Publisher,Genres,Moods," +
            "Tags,Content Warnings,Lists,Date Added,Date Started,Date Finished,Rating,Review," +
            "Review Contains Spoilers," +
            "Sponsored Review,Review Date,Review URL,Review Media URL,Private Notes,Owned,Compilation"
    private val hardcoverColumns = HARDCOVER_HEADER.split(',')
    private val storyDate = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT)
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
                    ExportFormat.Goodreads -> HEADER to CsvBook::goodreads
                    ExportFormat.StoryGraph -> STORYGRAPH_HEADER to CsvBook::storyGraph
                    ExportFormat.Hardcover -> HARDCOVER_HEADER to CsvBook::hardcover
                    ExportFormat.Profile -> error("Reading Profile requires the JSON writer.")
                }
            append(header).append("\r\n")
            val shelves = if (categories) categoryShelves(snapshot.categories) else emptyMap()
            snapshot.books.filter { it.edition != null || unmatched }.forEach { book ->
                val row = CsvBook(book, snapshot.zone, shelves[book.id].orEmpty(), reviews)
                val values = fields(row)
                append(values.joinToString(",") { escape(it?.toString().orEmpty()) }).append("\r\n")
            }
        }

    private class CsvBook(
        private val book: ExportBook,
        private val zone: ZoneId,
        categoryNames: List<String>,
        includeReview: Boolean,
    ) {
        private val shelves = categoryNames.filter(String::isNotBlank).distinct().joinToString(", ")
        private val review = book.review.takeIf { includeReview }
        private val finished = book.reads.filter { it.outcome == ReadThroughOutcome.FINISHED }
        private val last = finished.maxByOrNull { it.endedAt ?: Instant.MIN }
        private val end = last?.endedAt?.atZone(last.zone())
        private val added = book.addedAt.atZone(zone)
        private val isbn10 =
            (book.edition?.let { it.isbn10 } ?: book.localIsbn10.takeIf { book.edition == null })
                ?.takeIf(isbn::matches)
        private val isbn13 =
            (book.edition?.let { it.isbn13 } ?: book.localIsbn13.takeIf { book.edition == null })
                ?.takeIf(isbn::matches)
        private val shelf =
            when (book.state) {
                BookState.FINISHED -> "read"
                BookState.READING, BookState.PAUSED -> "currently-reading"
                BookState.NOT_STARTED -> "to-read"
                BookState.ABANDONED -> "did-not-finish"
            }

        fun goodreads(): List<Any?> =
            listOf(
                "",
                book.title,
                book.authors.firstOrNull(),
                book.firstAuthorSortName,
                book.authors.drop(1).joinToString(", "),
                isbn10,
                isbn13,
                book.rating?.roundToInt() ?: 0,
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

        private val catalogTitle get() = book.edition?.title?.takeIf(String::isNotBlank) ?: book.title
        private val catalogAuthors get() =
            book.edition
                ?.authors
                .orEmpty()
                .ifEmpty { book.authors }
                .joinToString(", ")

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
                    "Author" to catalogAuthors,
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

        fun storyGraph(): List<Any?> {
            val dates =
                finished.sortedByDescending { it.endedAt }.mapNotNull { read ->
                    val ended = read.endedAt?.atZone(read.zone()) ?: return@mapNotNull null
                    "${read.startedAt.atZone(ended.zone).format(date)}-${ended.format(date)}"
                }
            return listOf(
                catalogTitle,
                catalogAuthors,
                "",
                isbn13 ?: isbn10,
                "digital",
                shelf,
                added.format(storyDate),
                end?.format(storyDate),
                dates.joinToString(", "),
                finished.size,
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                book.rating,
                review,
                "",
                "",
                shelves,
                "",
            )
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
