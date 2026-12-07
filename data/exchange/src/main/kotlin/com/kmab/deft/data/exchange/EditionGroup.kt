package com.kmab.deft.data.exchange

import java.util.Locale

internal data class EditionGroup(
    val representative: Long,
    val members: Set<Long>,
) {
    init {
        require(members.size >= 2 && representative in members)
    }
}

private val punctuation = Regex("[^\\p{L}\\p{N}]+")

private fun String.matchText() = lowercase(Locale.ROOT).replace(punctuation, " ").trim()

/** Confirmed work IDs take precedence when two unrelated works have the same title and credits. */
internal fun suggestEditionGroups(books: List<ExportBook>): List<EditionGroup> {
    val credits =
        books.associate { book ->
            val title = book.title.matchText()
            val authors =
                book.authors
                    .map { it.matchText() }
                    .filter(String::isNotBlank)
                    .sorted()
            book.id to if (title.isNotEmpty() && authors.isNotEmpty()) listOf(title) + authors else emptyList()
        }
    val works =
        books.groupBy { credits.getValue(it.id) }.mapValues { (_, values) ->
            values.mapNotNull { it.edition?.workId }.distinct().singleOrNull()
        }
    return books
        .groupBy { book ->
            val credit = credits.getValue(book.id)
            val work = book.edition?.workId ?: works[credit].takeIf { credit.isNotEmpty() }
            when {
                work != null -> listOf("work", work)
                credit.isNotEmpty() -> listOf("title and authors") + credit
                book.edition != null -> listOf("edition", book.edition.editionId)
                else -> listOf("book", book.id.toString())
            }
        }.values
        .filter { it.size > 1 }
        .map { group ->
            val representative = group.firstOrNull { it.edition != null } ?: group.first()
            EditionGroup(representative.id, group.mapTo(linkedSetOf()) { it.id })
        }
}
