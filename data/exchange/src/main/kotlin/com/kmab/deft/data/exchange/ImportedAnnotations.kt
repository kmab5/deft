package com.kmab.deft.data.exchange

import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.HighlightEntity
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.LayoutKind
import org.json.JSONObject
import java.time.Instant

/** Restores anchored annotations and returns how many were left out because their identifier is already in use. */
internal suspend fun importAnnotations(
    db: AppDatabase,
    target: ImportTarget,
    source: ImportBook,
    incoming: Boolean,
    now: Instant,
): Int {
    val marks = if (source.hash == target.hash) restorableMarks(target, source) else emptyList()
    if (marks.isEmpty()) return 0
    val dao = db.highlightDao()
    val local =
        dao.getNotesForBook(target.id).filter { it.color != null }.associateBy {
            AnnotationAnchors.key(target.hash, it.id, it.createdAt)
        }
    var clashes = 0
    for (mark in marks.distinctBy { it.key }) {
        val existing = local[mark.key]?.id?.let { dao.findById(it) }
        // Derived negative primary keys survive local edits, reattachment, repeated imports and re-export.
        val id = mark.key.toLong(radix = 16).inv()
        when {
            existing != null -> {
                val merged = existing.mergeText(mark, incoming)
                if (merged != existing) dao.update(merged.copy(updatedAt = now))
            }
            dao.findById(id) != null -> clashes++
            else ->
                dao.insert(
                    HighlightEntity(
                        id = id,
                        bookId = target.id,
                        locator = mark.locator,
                        text = mark.quote.orEmpty(),
                        color = mark.color,
                        note = mark.note,
                        totalProgression = mark.progression,
                        createdAt = now,
                        updatedAt = now,
                        underline = mark.underline,
                    ),
                )
        }
    }
    return clashes
}

private fun restorableMarks(
    target: ImportTarget,
    source: ImportBook,
): List<ImportedMark> {
    val fixed = BookFormat.valueOf(target.format).layout == LayoutKind.FIXED
    return source.annotations.filter {
        it.hash == target.hash && JSONObject(it.locator).getJSONObject("locations").has("page") == fixed
    }
}

private fun HighlightEntity.mergeText(
    mark: ImportedMark,
    incoming: Boolean,
): HighlightEntity {
    val mergedNote = if (incoming || note.isNullOrBlank()) mark.note ?: note else note
    val mergedText = if (incoming || text.isBlank()) mark.quote ?: text else text
    return copy(note = mergedNote, text = mergedText)
}
