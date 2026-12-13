package com.kmab.deft.data.exchange

import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.BookAuthorEntity
import com.kmab.deft.core.database.entity.BookEntity
import com.kmab.deft.core.database.entity.EditionMatchEntity
import com.kmab.deft.core.database.entity.ImportUndoEntity
import com.kmab.deft.core.model.sortTitle
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

internal class RevisionMetadata(
    private val db: AppDatabase,
) {
    private val dao = db.matchingDao()
    private var authorIds: Set<Long>? = null

    suspend fun apply(
        change: RevisionChange,
        batch: String,
    ) {
        val book = requireNotNull(db.bookDao().findByHash(change.key))
        val before = snapshot(book, change.field)
        when (change.field) {
            TITLE -> setTitle(book, change.incoming)
            AUTHORS -> {
                val ids =
                    change.incoming.jsonArray
                        .map {
                            db.authorDao().getOrCreate(
                                it.jsonPrimitive.content,
                            )
                        }.distinct()
                setAuthors(book.id, JsonArray(ids.map(::JsonPrimitive)))
            }
            EDITION -> {
                val incoming = change.incoming
                val edition =
                    if (incoming == JsonNull) {
                        null
                    } else {
                        val prior = dao.getMatch(book.id)
                        val replacement = incoming.jsonObject.toEdition(book)
                        if (prior?.editionId == replacement.editionId) {
                            prior.copy(
                                workId = replacement.workId,
                                isbn10 = replacement.isbn10,
                                isbn13 = replacement.isbn13,
                            )
                        } else {
                            replacement
                        }
                    }
                setEdition(book.id, edition)
            }
        }
        val after = snapshot(requireNotNull(db.bookDao().getById(book.id)), change.field)
        dao.logImport(
            ImportUndoEntity(
                batch = batch,
                hash = change.key,
                field = change.field,
                label = change.label,
                previous = before.toString(),
                applied = after.toString(),
            ),
        )
    }

    @Suppress("ReturnCount") // A missing book or later edit retains its undo record.
    suspend fun revert(entry: ImportUndoEntity): Boolean {
        val book = db.bookDao().findByHash(entry.hash) ?: return false
        if (snapshot(book, entry.field) != Json.parseToJsonElement(entry.applied)) return false
        val before = Json.parseToJsonElement(entry.previous)
        if (entry.field == AUTHORS && before != JsonNull) {
            val available =
                authorIds ?: db
                    .organizationDao()
                    .authors()
                    .map { it.id }
                    .toSet()
                    .also { authorIds = it }
            if (before.jsonArray.any { it.jsonPrimitive.long !in available }) return false
        }
        when (entry.field) {
            TITLE -> setTitle(book, before)
            AUTHORS -> setAuthors(book.id, before)
            EDITION -> setEdition(book.id, if (before == JsonNull) null else before.jsonObject.toEdition(book))
        }
        dao.forgetImportUndo(entry.id)
        return true
    }

    private suspend fun snapshot(
        book: BookEntity,
        field: String,
    ): JsonElement =
        when (field) {
            TITLE -> JsonPrimitive(book.titleOverride)
            AUTHORS -> {
                val ids = db.organizationDao().overriddenAuthorIds(book.id)
                if (ids.isEmpty() && !book.hideExtractedAuthors) JsonNull else JsonArray(ids.map(::JsonPrimitive))
            }
            else -> dao.getMatch(book.id)?.complete() ?: JsonNull
        }

    private suspend fun setTitle(
        book: BookEntity,
        value: JsonElement,
    ) {
        val title = value.jsonPrimitive.contentOrNull
        dao.changeTitle(book.id, title, sortTitle(title ?: book.title))
    }

    private suspend fun setAuthors(
        id: Long,
        value: JsonElement,
    ) {
        dao.clearAuthorOverrides(id)
        if (value == JsonNull) return
        val links =
            value.jsonArray.mapIndexed {
                position,
                author,
                ->
                BookAuthorEntity(id, author.jsonPrimitive.long, position, true)
            }
        dao.hideExtractedAuthors(id, links.isEmpty())
        db.organizationDao().putAuthorLinks(links)
    }

    private suspend fun setEdition(
        id: Long,
        match: EditionMatchEntity?,
    ) {
        if (match == null) dao.clearMatch(id) else dao.save(match)
        dao.entry(id)?.let {
            dao.queue(
                it.copy(
                    status =
                        if (match ==
                            null
                        ) {
                            "Unchecked"
                        } else {
                            "Matched"
                        },
                    candidates = "[]",
                    automatic = false,
                ),
            )
        }
    }
}

private fun EditionMatchEntity.complete(): JsonObject =
    buildJsonObject {
        portable().forEach { (key, value) -> put(key, value) }
        put("canonicalTitle", canonicalTitle)
        put("canonicalAuthors", canonicalAuthors)
        year?.let { put("year", it) }
        coverId?.let { put("coverId", it) }
    }

private fun JsonObject.toEdition(book: BookEntity) =
    EditionMatchEntity(
        bookId = book.id,
        editionId = getValue("editionId").jsonPrimitive.content,
        workId = get("workId")?.jsonPrimitive?.content.orEmpty(),
        canonicalTitle = get("canonicalTitle")?.jsonPrimitive?.content ?: book.titleOverride ?: book.title,
        canonicalAuthors = get("canonicalAuthors")?.jsonPrimitive?.content ?: "[]",
        isbn10 = get("isbn10")?.jsonPrimitive?.content,
        isbn13 = get("isbn13")?.jsonPrimitive?.content,
        year = get("year")?.jsonPrimitive?.content,
        coverId = get("coverId")?.jsonPrimitive?.long,
    )
