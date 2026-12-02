package com.kmab.deft.data.exchange

import com.kmab.deft.core.model.BookState
import com.kmab.deft.core.model.ReadThroughOutcome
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
    private const val YEAR_DIGITS = 4
    private val date = DateTimeFormatter.ofPattern("yyyy/MM/dd", Locale.ROOT)
    private val separators = Regex("[^\\p{L}\\p{N}]+")
    private val isbn = Regex("[0-9]{9}[0-9X]|[0-9]{13}")

    fun write(
        snapshot: ExportSnapshot,
        unmatched: Boolean = false,
        reviews: Boolean = false,
    ): String =
        buildString {
            append(HEADER).append("\r\n")
            val shelves = categoryShelves(snapshot.categories)
            snapshot.books.filter { it.edition != null || unmatched }.forEach { book ->
                val finished = book.reads.filter { it.outcome == ReadThroughOutcome.FINISHED }
                val last = finished.maxByOrNull { it.endedAt ?: java.time.Instant.MIN }
                val endedDate =
                    last?.endedAt?.atZone(last.endZoneOffsetSeconds?.let(ZoneOffset::ofTotalSeconds) ?: snapshot.zone)
                val shelf =
                    when (book.state) {
                        BookState.FINISHED -> "read"
                        BookState.READING, BookState.PAUSED -> "currently-reading"
                        BookState.NOT_STARTED -> "to-read"
                        BookState.ABANDONED -> "did-not-finish"
                    }
                val values =
                    listOf(
                        "",
                        book.title,
                        book.authors.firstOrNull(),
                        book.firstAuthorSortName,
                        book.authors.drop(1).joinToString(", "),
                        book.edition?.isbn10?.takeIf(isbn::matches),
                        book.edition?.isbn13?.takeIf(isbn::matches),
                        book.rating?.roundToInt() ?: 0,
                        "",
                        book.publisher,
                        book.format,
                        book.pages,
                        book.year?.take(YEAR_DIGITS)?.toIntOrNull(),
                        "",
                        endedDate?.format(date),
                        book.addedAt.atZone(snapshot.zone).format(date),
                        shelves[book.id]
                            .orEmpty()
                            .filter(String::isNotBlank)
                            .distinct()
                            .joinToString(", "),
                        "",
                        shelf,
                        book.review.takeIf { reviews },
                        "",
                        "",
                        finished.size,
                        "",
                    )
                append(values.joinToString(",") { escape(it?.toString().orEmpty()) }).append("\r\n")
            }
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
