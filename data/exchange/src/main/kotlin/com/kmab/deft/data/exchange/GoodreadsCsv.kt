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

object GoodreadsCsv {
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
        storyGraph: Boolean = false,
    ): String =
        buildString {
            append(if (storyGraph) STORYGRAPH_HEADER else HEADER).append("\r\n")
            val shelves = if (categories) categoryShelves(snapshot.categories) else emptyMap()
            snapshot.books.filter { it.edition != null || unmatched }.forEach { book ->
                val row = CsvBook(book, snapshot.zone, shelves[book.id].orEmpty(), reviews)
                val values = if (storyGraph) row.storyGraph() else row.goodreads()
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

        fun storyGraph(): List<Any?> {
            val dates =
                finished.sortedByDescending { it.endedAt }.mapNotNull { read ->
                    val ended = read.endedAt?.atZone(read.zone()) ?: return@mapNotNull null
                    "${read.startedAt.atZone(ended.zone).format(date)}-${ended.format(date)}"
                }
            return listOf(
                book.edition?.title?.takeIf(String::isNotBlank) ?: book.title,
                book.edition
                    ?.authors
                    .orEmpty()
                    .ifEmpty { book.authors }
                    .joinToString(", "),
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
