package com.kmab.deft.data.exchange

import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.BookState
import com.kmab.deft.core.model.ReadThroughOutcome
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.InputStream
import java.nio.ByteBuffer
import java.time.Instant

internal data class ImportedAttempt(
    val startedAt: Instant?,
    val endedAt: Instant?,
    val outcome: ReadThroughOutcome,
    val rating: Double? = null,
    val dayPrecision: Boolean = false,
) {
    init {
        require(startedAt == null || endedAt == null || startedAt <= endedAt) { "A read ends before it starts." }
        require(outcome != ReadThroughOutcome.FINISHED || endedAt != null) { "A finished read needs an end date." }
        require(outcome != ReadThroughOutcome.IN_PROGRESS || endedAt == null) { "Active reads have no end date." }
        startedAt?.toEpochMilli()
        endedAt?.toEpochMilli()
    }
}

internal data class ImportBook(
    val title: String,
    val authors: List<String>,
    val hash: String? = null,
    val edition: String? = null,
    val isbns: Set<String> = emptySet(),
    val rating: Double? = null,
    val favorite: Boolean? = null,
    val review: String? = null,
    val attempts: List<ImportedAttempt> = emptyList(),
    val categories: Map<String, Double?> = emptyMap(),
    val state: BookState? = null,
    val explicitRating: Boolean = true,
    val annotations: List<ImportedMark> = emptyList(),
    val format: BookFormat? = null,
) {
    init {
        require(title.isNotBlank()) { "A book is missing its title." }
        require(categories.keys.all { it.isNotBlank() && it.length <= CATEGORY_LIMIT }) { "Invalid category name." }
    }

    private companion object {
        const val CATEGORY_LIMIT = 240
    }
}

internal data class ReadingImportFile(
    val format: String,
    val books: List<ImportBook>,
    val notices: Set<String>,
) {
    companion object {
        private const val MAX_BYTES = 16 * 1024 * 1024
        internal const val MAX_BOOKS = 25_000

        fun parse(input: InputStream): ReadingImportFile {
            val bytes = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(bytes.size() + count <= MAX_BYTES) { "Choose a file smaller than 16 MiB." }
                bytes.write(buffer, 0, count)
            }
            val text =
                Charsets.UTF_8
                    .newDecoder()
                    .decode(
                        ByteBuffer.wrap(bytes.toByteArray()),
                    ).toString()
                    .removePrefix("\uFEFF")
            val file = if (text.trimStart().startsWith("{")) profile(text) else parseCatalogCsv(text)
            require(file.books.size <= MAX_BOOKS) { "Import up to 25,000 books at a time." }
            return file.copy(books = file.books.distinct())
        }
    }
}

private const val MAX_POSITION = 1_000_000_000.0

private fun profile(text: String): ReadingImportFile {
    val json = Json.parseToJsonElement(text).jsonObject
    require(json["schemaVersion"] == JsonPrimitive(1)) { "Unsupported Reading Profile version." }
    val categories = mutableMapOf<String, MutableMap<String, Double?>>()
    for (value in json.array("categories")) {
        val category = value.jsonObject
        val name = category.string("name") ?: error("Missing category name.")
        for (entry in category.getValue("members").jsonArray) {
            val member = entry.jsonObject
            categories.getOrPut(member.getValue("contentHash").jsonPrimitive.content) { mutableMapOf() }[name] =
                member["position"]?.takeUnless { it == JsonNull }?.jsonPrimitive?.double?.also {
                    require(it.isFinite() && kotlin.math.abs(it) <= MAX_POSITION) { "Invalid category position." }
                }
        }
    }
    val books = json.getValue("books").jsonArray.map { profileBook(it.jsonObject, categories) }
    val notes =
        buildSet {
            if (books.isNotEmpty()) add("Session totals, reading positions and reader settings stay local.")
            if (json.getValue("books").jsonArray.any { it.jsonObject.array("annotations").isNotEmpty() }) {
                add(
                    "Only anchored notes and highlights from the identical file can be restored.",
                )
            }
            if (categories.isNotEmpty()) {
                add(
                    "Category names, membership and positions are included. Category types and ratings stay local.",
                )
            }
        }
    return ReadingImportFile("Reading Profile", books, notes)
}

private fun profileBook(
    json: JsonObject,
    categories: Map<String, Map<String, Double?>>,
): ImportBook {
    val hash = requireNotNull(json.string("contentHash")).lowercase()
    require(hash.matches(Regex("[a-f0-9]{64}"))) { "Invalid book content hash." }
    val edition = json["editionMatch"]?.jsonObject
    val attempts =
        json.getValue("readThroughs").jsonArray.map { row ->
            val value = row.jsonObject
            ImportedAttempt(
                Instant.parse(value.getValue("startedAt").jsonPrimitive.content),
                value.string("endedAt")?.let(Instant::parse),
                ReadThroughOutcome.valueOf(value.getValue("outcome").jsonPrimitive.content),
                value.rating("rating"),
            )
        }
    val override = json.rating("ratingOverride")
    return ImportBook(
        title = requireNotNull(json.string("title")),
        authors =
            json.getValue("authors").jsonArray.map {
                require(it.jsonPrimitive.isString)
                it.jsonPrimitive.content
            },
        hash = hash,
        format = BookFormat.valueOf(requireNotNull(json.string("format"))),
        edition = edition?.takeIf { it.string("provider") == "openlibrary" }?.string("editionId"),
        isbns = listOfNotNull(edition?.string("isbn10"), edition?.string("isbn13")).toSet(),
        rating = override ?: json.rating("rating"),
        favorite = json["favorite"]?.jsonPrimitive?.boolean,
        review = json.string("review"),
        attempts = attempts,
        categories = categories[hash].orEmpty(),
        state = json.string("state")?.let(BookState::valueOf),
        explicitRating = override != null || attempts.none { it.rating != null },
        annotations =
            json
                .array(
                    "annotations",
                ).mapNotNull { AnnotationAnchors.parse(org.json.JSONObject(it.toString())) },
    )
}

private fun JsonObject.array(key: String): JsonArray = get(key)?.jsonArray ?: JsonArray(emptyList())

private fun JsonObject.string(key: String): String? =
    get(key)?.takeUnless { it == JsonNull }?.jsonPrimitive?.let {
        require(it.isString) { "Invalid $key in profile." }
        it.content
    }

private fun JsonObject.rating(key: String) =
    get(key)
        ?.takeUnless {
            it == JsonNull
        }?.jsonPrimitive
        ?.double
        ?.let(::importRating)

internal fun importRating(value: Double): Double {
    com.kmab.deft.core.model
        .BookAssessment(rating = value)
    return value
}
