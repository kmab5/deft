package com.kmab.deft.data.exchange

import com.kmab.deft.core.model.BookState
import com.kmab.deft.core.model.ReadThroughOutcome
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import kotlin.math.roundToInt

internal fun parseCatalogCsv(text: String): ReadingImportFile {
    val rows = csvRows(text).iterator()
    require(rows.hasNext()) { "This file is empty." }
    val header = rows.next().map { it.trim() }
    require(header.distinct().size == header.size && "Title" in header) { "Invalid library CSV header." }
    val format =
        when {
            "Exclusive Shelf" in header && "Author" in header -> ExportFormat.Goodreads
            "Read Status" in header && "Authors" in header -> ExportFormat.StoryGraph
            "Status" in header && "Author" in header && "Hardcover Book ID" in header -> ExportFormat.Hardcover
            else -> throw IllegalArgumentException("Choose a Goodreads, StoryGraph or Hardcover library CSV.")
        }
    val notices = mutableSetOf<String>()
    val books = mutableListOf<ImportBook>()
    for (row in rows) {
        if (row.size == 1 && row.single().isBlank()) continue
        require(row.size == header.size) { "CSV row ${books.size + 2} has the wrong number of columns." }
        require(books.size < ReadingImportFile.MAX_BOOKS) { "Import up to 25,000 books at a time." }
        val fields = header.zip(row.map { it.trim() }).toMap()
        books += csvBook(fields, format, notices)
    }
    return ReadingImportFile(format.label, books, notices)
}

private const val MAX_COLUMNS = 128
private const val STATUS_PREVIEW_LENGTH = 80
private const val MAX_STARS = 5.0

private fun csvRows(text: String): Sequence<List<String>> =
    sequence {
        val csv = CsvCursor(text)
        while (csv.hasRow()) yield(csv.readRow())
    }

private class CsvCursor(
    private val text: String,
) {
    private var offset = 0

    fun hasRow() = offset < text.length

    fun readRow(): List<String> =
        buildList {
            do {
                require(size < MAX_COLUMNS) { "Too many CSV columns." }
                add(if (text.getOrNull(offset) == '"') quotedField() else unquotedField())
            } while (consume(','))
            val ended = consume('\r')
            require(consume('\n') || ended || !hasRow()) { "Unexpected character after a quoted CSV field." }
        }

    private fun consume(ch: Char): Boolean {
        val matches = text.getOrNull(offset) == ch
        if (matches) offset++
        return matches
    }

    private fun quotedField(): String =
        buildString {
            offset++
            do {
                val end = text.indexOf('"', offset)
                require(end >= 0) { "CSV ends inside a quoted field." }
                append(text, offset, end)
                offset = end + 1
                val escaped = consume('"')
                if (escaped) append('"')
            } while (escaped)
        }

    private fun unquotedField(): String {
        val start = offset
        while (offset < text.length && text[offset] !in ",\r\n") {
            require(text[offset] != '"') { "Invalid quoting in CSV." }
            offset++
        }
        return text.substring(start, offset)
    }
}

private fun csvBook(
    fields: Map<String, String>,
    format: ExportFormat,
    notices: MutableSet<String>,
): ImportBook {
    val rating = fields.field("My Rating", "Star Rating", "Rating")?.toDouble()?.takeUnless { it == 0.0 }
    require(rating == null || rating in 0.0..MAX_STARS) { "Invalid CSV rating." }
    val rounded = rating?.let { (it * 2).roundToInt().coerceAtLeast(1) / 2.0 }
    if (rounded != rating) notices += "Fractional ratings are rounded to the nearest half star."
    val state = fields.field("Exclusive Shelf", "Read Status", "Status")?.let(::csvState)
    val attempts = fields.datedAttempts(format, state)
    if (state != null && state != BookState.NOT_STARTED && attempts.none { it.outcome == state.outcome() }) {
        notices += "Undated shelves use the import date when a new read-through is needed."
    }
    val readCount = fields.field("Read Count")?.toInt()
    require(readCount == null || readCount >= 0) { "Invalid read count." }
    if (readCount != null && readCount > attempts.count { it.outcome == ReadThroughOutcome.FINISHED }) {
        notices += "Extra read counts without individual dates are skipped."
    }
    return ImportBook(
        title = fields.getValue("Title"),
        authors = listOfNotNull(fields.field("Author", "Authors")),
        isbns = listOfNotNull(fields.field("ISBN", "ISBN 10"), fields.field("ISBN13", "ISBN 13", "ISBN/UID")).toSet(),
        rating = rounded,
        review = fields.field("My Review", "Review"),
        state = state,
        attempts = attempts,
        categories =
            fields
                .field("Bookshelves", "Tags")
                .orEmpty()
                .split(',')
                .map(String::trim)
                .filter(String::isNotBlank)
                .associateWith { null },
    )
}

private fun Map<String, String>.field(vararg names: String): String? =
    names.firstNotNullOfOrNull { get(it)?.takeIf(String::isNotBlank) }

internal fun BookState.outcome(): ReadThroughOutcome? =
    when (this) {
        BookState.NOT_STARTED -> null
        BookState.READING -> ReadThroughOutcome.IN_PROGRESS
        BookState.FINISHED -> ReadThroughOutcome.FINISHED
        BookState.ABANDONED -> ReadThroughOutcome.ABANDONED
        BookState.PAUSED -> ReadThroughOutcome.PAUSED
    }

private fun csvState(raw: String): BookState =
    when (raw.lowercase(Locale.ROOT).replace(' ', '-')) {
        "read", "finished" -> BookState.FINISHED
        "currently-reading", "reading" -> BookState.READING
        "to-read", "want-to-read", "want-to-read-it" -> BookState.NOT_STARTED
        "paused", "on-hold" -> BookState.PAUSED
        "did-not-finish", "dnf", "abandoned" -> BookState.ABANDONED
        else -> throw IllegalArgumentException("Unknown reading status: ${raw.take(STATUS_PREVIEW_LENGTH)}.")
    }

private fun Map<String, String>.datedAttempts(
    format: ExportFormat,
    state: BookState?,
): List<ImportedAttempt> {
    fun attempt(
        start: Instant?,
        end: Instant?,
        outcome: ReadThroughOutcome,
    ) = ImportedAttempt(start ?: end, end, outcome, dayPrecision = true)
    val dates = mutableListOf<ImportedAttempt>()
    when (format) {
        ExportFormat.Goodreads ->
            field("Date Read")?.let {
                dates += attempt(null, date(it, "uuuu/MM/dd"), ReadThroughOutcome.FINISHED)
            }
        ExportFormat.StoryGraph -> {
            field("Dates Read")?.split(',')?.forEach {
                val range = it.trim().split('-')
                require(range.size == 2) { "Invalid StoryGraph reading dates." }
                dates +=
                    attempt(
                        date(range.first(), "uuuu/MM/dd"),
                        date(range.last(), "uuuu/MM/dd"),
                        ReadThroughOutcome.FINISHED,
                    )
            }
            if (dates.isEmpty()) {
                field("Last Date Read")?.let {
                    dates += attempt(null, date(it, "dd/MM/uuuu"), ReadThroughOutcome.FINISHED)
                }
            }
        }
        ExportFormat.Hardcover -> {
            val starts = field("Date Started")?.split(',').orEmpty().map { date(it, "uuuu-MM-dd") }
            val ends = field("Date Finished")?.split(',').orEmpty().map { date(it, "uuuu-MM-dd") }
            ends.forEachIndexed { i, end -> dates += attempt(starts.getOrNull(i), end, ReadThroughOutcome.FINISHED) }
            starts.drop(ends.size).forEach { start ->
                val outcome = state?.outcome()
                if (outcome != null && outcome != ReadThroughOutcome.FINISHED) dates += attempt(start, null, outcome)
            }
        }
        ExportFormat.Profile -> error("Unexpected CSV format.")
    }
    return dates.sortedBy { it.startedAt }
}

private fun date(
    value: String,
    pattern: String,
): Instant =
    LocalDate
        .parse(
            value.trim(),
            DateTimeFormatter.ofPattern(pattern, Locale.ROOT).withResolverStyle(ResolverStyle.STRICT),
        ).atStartOfDay(ZoneId.systemDefault())
        .toInstant()
