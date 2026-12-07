package com.kmab.deft.data.backup

import androidx.sqlite.db.SupportSQLiteDatabase
import com.kmab.deft.core.database.fixedPreferences
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.CategoryOrder
import com.kmab.deft.core.model.HighlightColor
import com.kmab.deft.core.model.ReadThroughOutcome
import org.json.JSONArray
import java.time.ZoneOffset

internal fun validateRestoredValues(db: SupportSQLiteDatabase) {
    validateEnum<BookFormat>(db, "books", "format")
    validateEnum<CategoryOrder>(db, "categories", "orderMode")
    validateEnum<HighlightColor>(db, "highlights", "color")
    validateEnum<ReadThroughOutcome>(db, "read_throughs", "outcome")
    val maxOffset = ZoneOffset.MAX.totalSeconds
    val invalidSession =
        """
        SELECT 1 FROM reading_sessions
        WHERE typeof(zoneOffsetSeconds) != 'integer' OR abs(zoneOffsetSeconds) > ?
            OR typeof(startedAt) != 'integer' OR typeof(endedAt) != 'integer'
            OR typeof(endedAt - startedAt) != 'integer'
            OR activeSeconds < 0 OR pagesTurned < 0
        LIMIT 1
        """.trimIndent()
    db.query(invalidSession, arrayOf(maxOffset)).use {
        require(!it.moveToFirst()) { "Invalid reading session in backup." }
    }
    db.query("SELECT DISTINCT format, readerPrefsJson FROM books WHERE readerPrefsJson IS NOT NULL").use { rows ->
        while (rows.moveToNext()) {
            val json = rows.getString(1)
            if (rows.getString(0) == BookFormat.TXT.name) {
                com.kmab.deft.core.model.TxtOptions
                    .fromJson(json)
            } else {
                require(fixedPreferences(json) != null) { "Invalid fixed-layout preferences in backup." }
            }
        }
    }
    db.query("SELECT canonicalAuthors FROM edition_matches").use { rows ->
        while (rows.moveToNext()) validateNames(JSONArray(rows.getString(0)))
    }
    db.query("SELECT candidates FROM matching_queue").use { rows ->
        while (rows.moveToNext()) validateCandidates(JSONArray(rows.getString(0)))
    }
}

private inline fun <reified T : Enum<T>> validateEnum(
    db: SupportSQLiteDatabase,
    table: String,
    column: String,
) {
    val known = enumValues<T>().map { it.name }.toSet()
    db.query("SELECT DISTINCT $column FROM $table").use { rows ->
        while (rows.moveToNext()) require(rows.getString(0) in known) { "Invalid $column in backup." }
    }
}

private fun validateNames(values: JSONArray) {
    for (i in 0 until values.length()) require(values.get(i) is String) { "Invalid edition metadata." }
}

private fun validateCandidates(candidates: JSONArray) {
    for (i in 0 until candidates.length()) {
        val edition = candidates.getJSONObject(i)
        require(listOf("id", "work", "title").all { edition.get(it) is String }) { "Invalid edition in backup." }
        validateNames(edition.getJSONArray("authors"))
        validateNames(edition.getJSONArray("isbns"))
    }
}
