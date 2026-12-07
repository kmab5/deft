package com.kmab.deft.data.exchange

import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.HighlightEntity
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.LayoutKind
import org.json.JSONObject
import java.time.Instant

internal suspend fun importAnnotations(
    db: AppDatabase,
    target: ImportTarget,
    source: ImportBook,
    incoming: Boolean,
    now: Instant,
) {
    if (source.hash != target.hash) return
    val fixed = BookFormat.valueOf(target.format).layout == LayoutKind.FIXED
    val marks =
        source.annotations.filter {
            it.hash == target.hash && JSONObject(it.locator).getJSONObject("locations").has("page") == fixed
        }
    if (marks.isEmpty()) return
    val dao = db.highlightDao()
    val local =
        dao.getNotesForBook(target.id).filter { it.color != null }.associateBy {
            AnnotationAnchors.key(target.hash, it.id, it.createdAt)
        }
    for (mark in marks.distinctBy { it.key }) {
        val existing = local[mark.key]?.id?.let { dao.findById(it) }
        if (existing != null) {
            val merged = existing.mergeText(mark, incoming)
            if (merged != existing) dao.update(merged.copy(updatedAt = now))
        } else {
            // Derived negative primary keys survive local edits, reattachment, repeated imports and re-export.
            val id = mark.key.toLong(radix = 16).inv()
            require(dao.findById(id) == null) { "This annotation identifier is already used by another book." }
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
}

private fun HighlightEntity.mergeText(
    mark: ImportedMark,
    incoming: Boolean,
): HighlightEntity {
    val mergedNote = if (incoming || note.isNullOrBlank()) mark.note ?: note else note
    val mergedText = if (incoming || text.isBlank()) mark.quote ?: text else text
    return copy(note = mergedNote, text = mergedText)
}
