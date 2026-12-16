package com.kmab.deft.data.exchange

import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.BookState
import com.kmab.deft.core.model.BookTrackingSnapshot
import com.kmab.deft.core.model.FixedPreferences
import com.kmab.deft.core.model.ReadThrough
import com.kmab.deft.core.model.ReadingSession
import com.kmab.deft.core.model.StatGroup
import com.kmab.deft.tracking.StatsBook
import com.kmab.deft.tracking.StatsHistory
import java.time.Instant
import java.time.ZoneId

data class ExportEdition(
    val editionId: String,
    val workId: String?,
    val isbn10: String?,
    val isbn13: String?,
    val title: String? = null,
    val authors: List<String> = emptyList(),
)

data class ExportMark(
    val note: String?,
    val quote: String?,
    val chapter: String?,
    val page: Int?,
    val point: Pair<Double, Double>? = null,
    val pinColor: String? = null,
    val anchor: String? = null,
)

data class ExportBook(
    val id: Long,
    val hash: String,
    val title: String,
    val authors: List<String>,
    val format: String,
    val addedAt: Instant,
    val rating: Double? = null,
    val favorite: Boolean = false,
    val review: String? = null,
    val publisher: String? = null,
    val year: String? = null,
    val pages: Int? = null,
    val edition: ExportEdition? = null,
    val reads: List<ReadThrough> = emptyList(),
    val marks: List<ExportMark> = emptyList(),
    val firstAuthorSortName: String? = null,
    val localIsbn10: String? = null,
    val localIsbn13: String? = null,
    val fixedPreferences: FixedPreferences? = null,
    val ratingOverride: Double? = null,
    val identifiers: List<ProfileIdentifier> = emptyList(),
    val credits: List<ProfileCredit> = emptyList(),
    val authorCreditsHidden: Boolean = false,
) {
    internal val exchangeEdition get() =
        edition?.takeIf {
            identifiers.admitsLegacy(ProfileIdentifier("openlibrary", "edition", "edition", it.editionId))
        }
    internal val hasEditionIdentifier get() = edition != null || identifiers.any { it.scope == "edition" }
    val state get() = BookTrackingSnapshot(id, reads).state
}

data class ExportCategory(
    val name: String,
    val types: List<String>,
    val positions: Map<Long, Double>,
    val override: Double?,
)

data class ExportPrivacy(
    val reviews: Boolean = false,
    val notes: Boolean = false,
    val quotes: Boolean = false,
    val categories: Boolean = true,
    val editionIds: Boolean = true,
)

internal enum class ExportFormat(
    val label: String,
) {
    Profile("Reading Profile"),
    Goodreads("Goodreads CSV"),
    StoryGraph("StoryGraph CSV"),
    Hardcover("Hardcover CSV"),
}

enum class ExportFilter(
    val label: String,
) {
    All("All"),
    Favorites("Favorites"),
    Finished("Finished"),
}

/** Categories retain all eligible member IDs so a subset cannot disclose a category-wide override. */
class ExportSnapshot(
    val books: List<ExportBook>,
    val categories: List<ExportCategory>,
    val sessions: List<ReadingSession>,
    val zone: ZoneId = ZoneId.systemDefault(),
    val streakMinutes: Int = 1,
    private val resets: Map<StatGroup, Long> = emptyMap(),
) {
    fun filtered(filter: ExportFilter): ExportSnapshot {
        if (filter == ExportFilter.All) return this
        val included =
            books.filter {
                when (filter) {
                    ExportFilter.Favorites -> it.favorite
                    ExportFilter.Finished -> it.state == BookState.FINISHED
                    ExportFilter.All -> true
                }
            }
        val ids = included.mapTo(mutableSetOf()) { it.id }
        return ExportSnapshot(included, categories, sessions.filter { it.bookId in ids }, zone, streakMinutes, resets)
    }

    val noteCount by lazy { books.sumOf { book -> book.marks.count { it.note != null } } }
    val quoteCount by lazy { books.sumOf { book -> book.marks.count { it.quote != null } } }
    val byId = books.associateBy { it.id }

    internal fun matchedOnly(): ExportSnapshot {
        val matched = books.filter { it.hasEditionIdentifier }
        val ids = matched.mapTo(mutableSetOf()) { it.id }
        return ExportSnapshot(matched, categories, sessions.filter { it.bookId in ids }, zone, streakMinutes, resets)
    }

    internal fun grouped(groups: List<EditionGroup>): ExportSnapshot {
        if (groups.isEmpty()) return this
        val owner = mutableMapOf<Long, Long>()
        val combined =
            groups.associate { group ->
                val members =
                    group.members.map { id ->
                        require(
                            owner.put(id, group.representative) == null,
                        ) { "An edition belongs to multiple groups." }
                        byId.getValue(id)
                    }
                val representative = byId.getValue(group.representative)
                val reads =
                    members
                        .flatMap { it.reads }
                        .sortedWith(compareBy({ it.startedAt }, { it.id }))
                        .map { it.copy(bookId = representative.id) }
                val latestRating = reads.lastOrNull { it.rating != null }?.rating
                representative.id to
                    representative.copy(
                        addedAt = members.minOf { it.addedAt },
                        reads = reads,
                        ratingOverride =
                            representative.ratingOverride ?: representative.rating?.takeIf { it != latestRating },
                        favorite = members.any { it.favorite },
                        marks = members.flatMap { it.marks },
                    )
            }
        val records = books.mapNotNull { if (it.id in owner) combined[it.id] else it }
        val memberships =
            categories.map { category ->
                val positions = mutableMapOf<Long, Double>()
                category.positions.forEach { (id, position) ->
                    val representative = owner[id] ?: id
                    positions.merge(representative, category.positions[representative] ?: position, ::minOf)
                }
                category.copy(positions = positions)
            }
        val activity = sessions.map { row -> owner[row.bookId]?.let { row.copy(bookId = it) } ?: row }
        return ExportSnapshot(records, memberships, activity, zone, streakMinutes, resets)
    }

    val history by lazy {
        StatsHistory(
            books.map {
                StatsBook(
                    it.id,
                    it.title,
                    it.authors,
                    BookFormat.valueOf(it.format),
                    it.pages,
                    0.0,
                    it.rating,
                    null,
                )
            },
            books.flatMap { it.reads },
            sessions,
            zone,
            resets,
        )
    }
}
