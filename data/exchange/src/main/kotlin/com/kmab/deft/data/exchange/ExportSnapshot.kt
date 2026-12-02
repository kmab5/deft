package com.kmab.deft.data.exchange

import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.BookTrackingSnapshot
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
)

data class ExportMark(
    val note: String?,
    val quote: String?,
    val chapter: String?,
    val page: Int?,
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
) {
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
)

/** Categories retain all eligible member IDs so a subset cannot disclose a category-wide override. */
class ExportSnapshot(
    val books: List<ExportBook>,
    val categories: List<ExportCategory>,
    val sessions: List<ReadingSession>,
    val zone: ZoneId = ZoneId.systemDefault(),
    val streakMinutes: Int = 1,
    private val resets: Map<StatGroup, Long> = emptyMap(),
) {
    val byId = books.associateBy { it.id }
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
