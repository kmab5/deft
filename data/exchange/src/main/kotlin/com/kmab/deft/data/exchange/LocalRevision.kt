package com.kmab.deft.data.exchange

import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.EditionMatchEntity
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal suspend fun AppDatabase.localRevision(): ProfileRevision {
    val dao = organizationDao()
    val people = dao.authors().associate { it.id to it.name }
    val credits = dao.effectiveAuthorLinks().groupBy { it.bookId }
    val editions = matchingDao().matches().associateBy { it.bookId }
    val hashes = mutableMapOf<Long, String>()
    val books = mutableMapOf<String, JsonObject>()
    val sql = "SELECT id,contentHash,COALESCE(titleOverride,title),ignored FROM books"
    openHelper.readableDatabase.query(sql).use { c ->
        while (c.moveToNext()) {
            val id = c.getLong(0)
            val hash = c.getString(1)
            hashes[id] = hash
            if (c.getInt(c.getColumnIndexOrThrow("ignored")) == 0) {
                books[hash] =
                    buildJsonObject {
                        put(TITLE, c.getString(2))
                        put(
                            AUTHORS,
                            JsonArray(
                                credits[id].orEmpty().map {
                                    JsonPrimitive(it.creditName ?: people.getValue(it.authorId))
                                },
                            ),
                        )
                        editions[id]?.let { put(EDITION, it.portable()) }
                    }
            }
        }
    }
    return categoriesRevision(books, hashes)
}

private suspend fun AppDatabase.categoriesRevision(
    books: Map<String, JsonObject>,
    hashes: Map<Long, String>,
): ProfileRevision {
    val dao = organizationDao()
    val members = dao.members().groupBy { it.categoryId }
    val links = dao.typeLinks().groupBy { it.categoryId }
    val types = dao.types().associate { it.id to it.name }
    val categories = dao.categories()
    val ambiguous =
        categories
            .groupingBy { it.name.lowercase() }
            .eachCount()
            .filterValues { it > 1 }
            .keys
    val values =
        categories.associate { category ->
            category.name to
                buildJsonObject {
                    put(
                        MEMBERS,
                        buildJsonObject {
                            members[category.id].orEmpty().forEach { put(hashes.getValue(it.bookId), it.position) }
                        },
                    )
                    put(
                        TYPES,
                        JsonArray(
                            links[category.id]
                                .orEmpty()
                                .map { types.getValue(it.typeId) }
                                .sorted()
                                .map(::JsonPrimitive),
                        ),
                    )
                }
        }
    return ProfileRevision(books, values, invalidCategories = ambiguous)
}

internal fun EditionMatchEntity.portable(): JsonObject =
    buildJsonObject {
        put("editionId", editionId)
        workId.takeIf(String::isNotBlank)?.let { put("workId", it) }
        isbn10?.let { put("isbn10", it) }
        isbn13?.let { put("isbn13", it) }
    }
