package com.kmab.deft.data.exchange

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.InputStream

internal const val TITLE = "title"
internal const val AUTHORS = "authors"
internal const val EDITION = "editionMatch"
internal const val MEMBERS = "members"
internal const val TYPES = "types"

internal data class ProfileRevision(
    val books: Map<String, JsonObject>,
    val categories: Map<String, JsonObject>,
    val issues: List<String> = emptyList(),
    val invalidCategories: Set<String> = emptySet(),
    val invalidBooks: Set<String> = emptySet(),
) {
    companion object {
        fun read(input: InputStream): ProfileRevision {
            val root = Json.parseToJsonElement(ReadingImportFile.readText(input)).jsonObject
            require(root["schemaVersion"] == JsonPrimitive(1) && ("books" in root || "categories" in root)) {
                "Choose a version 1 Deft profile."
            }
            val issues = mutableListOf<String>()
            val badBooks = mutableSetOf<String>()
            val badCategories = mutableSetOf<String>()
            val books = revisionEntries(root.array("books"), "contentHash", issues, badBooks, ::bookFields)
            val categories = revisionEntries(root.array("categories"), "name", issues, badCategories, ::categoryFields)
            return ProfileRevision(books, categories, issues, badCategories, badBooks)
        }
    }
}

private fun revisionEntries(
    entries: JsonArray,
    key: String,
    issues: MutableList<String>,
    invalid: MutableSet<String>,
    fields: (JsonObject) -> JsonObject,
): Map<String, JsonObject> {
    require(entries.size <= ReadingImportFile.MAX_BOOKS) { "Too many entries in the profile." }
    val result = mutableMapOf<String, JsonObject>()
    for ((index, item) in entries.withIndex()) {
        val row = item as? JsonObject
        val raw = (row?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
        val id = if (key == "contentHash") raw.lowercase() else raw
        val parsed =
            readEntry({
                issues += "${id.ifBlank { "Entry ${index + 1}" }} · $it"
                invalid += id
            }) {
                requireReadable(id !in result && id !in invalid) { "Duplicate identity." }
                requireReadable(id.isNotBlank()) { "Missing $key." }
                fields(requireNotNull(row))
            }
        if (parsed == null) result.remove(id) else result[id] = parsed
    }
    return result
}

private val hashPattern = Regex("[a-fA-F0-9]{64}")

private fun bookFields(row: JsonObject): JsonObject =
    buildJsonObject {
        require(hashPattern.matches(row.getValue("contentHash").jsonPrimitive.content))
        row[TITLE]?.let { put(TITLE, JsonPrimitive(nonblank(it))) }
        row[AUTHORS]?.let { put(AUTHORS, names(it)) }
        row[EDITION]?.let { raw ->
            if (raw == JsonNull) return@let
            val match = raw.jsonObject
            require(match["provider"] == JsonPrimitive("openlibrary"))
            require(Regex("OL[0-9]+M").matches(match.getValue("editionId").jsonPrimitive.content))
            match["workId"]?.takeUnless { it == JsonNull }?.let { require(Regex("OL[0-9]+W").matches(nonblank(it))) }
            put(
                EDITION,
                JsonObject(
                    match.filterKeys { it in setOf("editionId", "workId", "isbn10", "isbn13") }.filterValues {
                        it !=
                            JsonNull
                    },
                ),
            )
        }
    }

private fun categoryFields(row: JsonObject): JsonObject =
    buildJsonObject {
        require(nonblank(row.getValue("name")).length <= ImportBook.CATEGORY_LIMIT)
        row[TYPES]?.let {
            val types = names(it).map { name -> name.jsonPrimitive.content }
            require(types.all { name -> name.length <= ImportBook.CATEGORY_LIMIT })
            put(TYPES, JsonArray(types.distinctBy(String::lowercase).sorted().map(::JsonPrimitive)))
        }
        row[MEMBERS]?.let { raw ->
            put(
                MEMBERS,
                buildJsonObject {
                    val seen = mutableSetOf<String>()
                    raw.jsonArray.forEachIndexed { index, member ->
                        val hash = nonblank(member.jsonObject.getValue("contentHash")).lowercase()
                        require(hashPattern.matches(hash) && seen.add(hash))
                        val position = member.jsonObject["position"]?.jsonPrimitive?.double ?: (index + 1).toDouble()
                        require(position.isFinite() && kotlin.math.abs(position) <= MAX_ORDER)
                        put(hash, JsonPrimitive(position))
                    }
                },
            )
        }
    }

private fun nonblank(value: JsonElement): String =
    value.jsonPrimitive.run { content.also { require(isString && it.isNotBlank()) } }

private fun names(value: JsonElement) = value.jsonArray.map { JsonPrimitive(nonblank(it)) }.let(::JsonArray)

private const val MAX_ORDER = 1_000_000_000.0
