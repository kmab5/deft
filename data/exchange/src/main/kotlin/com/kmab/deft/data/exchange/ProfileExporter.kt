package com.kmab.deft.data.exchange

import com.kmab.deft.core.database.toJson
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/** Builds a portable model from the same scoped snapshot used for the preview. */
class ProfileExporter(
    private val snapshot: ExportSnapshot,
) {
    fun model(
        privacy: ExportPrivacy,
        appVersion: String,
        now: Instant,
    ): JSONObject {
        val summary = snapshot.history.summary(null, now.atZone(snapshot.zone).toLocalDate(), snapshot.streakMinutes)
        return JSONObject().apply {
            put("schemaVersion", 1)
            put("appVersion", appVersion)
            put("exportedAt", now.toString())
            put("books", JSONArray(snapshot.books.map { book(it, privacy) }))
            put(
                "categories",
                JSONArray(
                    if (privacy.categories) snapshot.categories.mapNotNull(::category) else emptyList<JSONObject>(),
                ),
            )
            put(
                "authors",
                JSONArray(
                    snapshot.books
                        .flatMap { it.authors }
                        .distinct()
                        .sorted(),
                ),
            )
            put(
                "stats",
                JSONObject().apply {
                    put("books", snapshot.books.size)
                    put("activeSeconds", summary.activeSeconds)
                    put("finishedReadThroughs", summary.finished)
                    put("currentStreakDays", summary.currentStreak)
                    put("longestStreakDays", summary.longestStreak)
                },
            )
        }
    }

    private fun book(
        value: ExportBook,
        privacy: ExportPrivacy,
    ) = JSONObject().apply {
        put("contentHash", value.hash)
        put("title", value.title)
        put("authors", JSONArray(value.authors))
        putBookMetadata(value, privacy)
        put("format", value.format)
        put("state", value.state.name)
        put("rating", value.rating ?: JSONObject.NULL)
        value.ratingOverride?.let { put("ratingOverride", it) }
        put("favorite", value.favorite)
        value.fixedPreferences?.let { put("fixedLayout", it.toJson()) }
        put("activeSeconds", snapshot.history.book(value.id).activeSeconds)
        put(
            "readThroughs",
            JSONArray(
                value.reads.map { read ->
                    JSONObject().apply {
                        put("outcome", read.outcome.name)
                        put("startedAt", read.startedAt.toString())
                        put("endedAt", read.endedAt?.toString())
                        read.rating?.let { put("rating", it) }
                    }
                },
            ),
        )
        value.exchangeEdition?.takeIf { privacy.editionIds }?.let {
            put(
                "editionMatch",
                JSONObject().apply {
                    put("provider", "openlibrary")
                    put("editionId", it.editionId)
                    put("workId", it.workId)
                    put("isbn10", it.isbn10.takeIf(value.identifiers::admitsIsbn))
                    put("isbn13", it.isbn13.takeIf(value.identifiers::admitsIsbn))
                },
            )
        }
        if (privacy.reviews) put("review", value.review)
        if (privacy.notes ||
            privacy.quotes
        ) {
            put("annotations", JSONArray(value.marks.mapNotNull { it.annotation(privacy) }))
        }
    }

    private fun JSONObject.putBookMetadata(
        value: ExportBook,
        privacy: ExportPrivacy,
    ) {
        if (value.authorCreditsHidden && value.authors.isEmpty()) put("authorCreditsHidden", true)
        val ids =
            value.identifiers +
                listOfNotNull(
                    value.localIsbn10.toIsbnIdentifier("isbn10"),
                    value.localIsbn13.toIsbnIdentifier("isbn13"),
                ).filter(value.identifiers::admitsLegacy)
        if (privacy.editionIds && ids.isNotEmpty()) {
            put("identifiers", JSONArray(ids.distinct().map { it.json() }))
        }
        if (value.credits.isNotEmpty()) put("credits", JSONArray(value.credits.map { it.json() }))
    }

    private fun ExportMark.annotation(privacy: ExportPrivacy): JSONObject? {
        val includedNote = note.takeIf { privacy.notes }
        val includedQuote = quote.takeIf { privacy.quotes }
        if (includedNote == null && includedQuote == null) return null
        return JSONObject().apply {
            put("note", includedNote)
            put("quote", includedQuote)
            put("chapter", chapter)
            put("page", page)
            anchor?.let { put("anchor", JSONObject(it)) }
            if (includedNote != null && point != null) {
                put("point", JSONObject().put("x", point.first).put("y", point.second))
                put("pinColor", pinColor)
            }
        }
    }

    private fun category(value: ExportCategory): JSONObject? {
        val members = value.positions.mapNotNull { (id, position) -> snapshot.byId[id]?.let { it to position } }
        if (members.isEmpty()) return null
        val ratings = members.mapNotNull { it.first.rating }
        return JSONObject().apply {
            put("name", value.name)
            put("types", JSONArray(value.types))
            put(
                "members",
                JSONArray(
                    members.map { (book, position) ->
                        JSONObject().put("contentHash", book.hash).put("position", position)
                    },
                ),
            )
            put("averageRating", ratings.takeIf { it.isNotEmpty() }?.average() ?: JSONObject.NULL)
            if (members.size == value.positions.size) put("ratingOverride", value.override)
        }
    }
}

private fun String?.toIsbnIdentifier(kind: String): ProfileIdentifier? =
    this?.takeIf(String::isNotBlank)?.let { ProfileIdentifier("isbn", kind, "edition", it).normalized() }
