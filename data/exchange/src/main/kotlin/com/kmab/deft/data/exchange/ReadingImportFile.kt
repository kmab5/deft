package com.kmab.deft.data.exchange

import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.BookState
import com.kmab.deft.core.model.ReadThroughOutcome
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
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
        requireReadable(startedAt == null || endedAt == null || startedAt <= endedAt) {
            "A read ends before it starts."
        }
        requireReadable(outcome != ReadThroughOutcome.FINISHED || endedAt != null) {
            "A finished read needs an end date."
        }
        requireReadable(outcome != ReadThroughOutcome.IN_PROGRESS || endedAt == null) {
            "Active reads have no end date."
        }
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
    val identifiers: List<ProfileIdentifier> = emptyList(),
    val credits: List<ProfileCredit> = emptyList(),
    val authorCreditsHidden: Boolean = false,
) {
    init {
        requireReadable(!authorCreditsHidden || (authors.isEmpty() && credits.none { it.role == "author" })) {
            "Hidden author credits must have an empty author list."
        }
        requireReadable(title.isNotBlank()) { "A book is missing its title." }
        requireReadable(categories.keys.all { it.isNotBlank() && it.length <= CATEGORY_LIMIT }) {
            "Invalid category name."
        }
    }

    companion object {
        const val CATEGORY_LIMIT = 240
    }
}

internal data class ReadingImportFile(
    val format: String,
    val books: List<ImportBook>,
    val notices: Set<String>,
    /** Rows or entries that could not be read. The preview lists them and they are never imported. */
    val skipped: List<ImportIssue> = emptyList(),
    val emptyCategories: Set<String> = emptySet(),
    val categoryDetails: Map<String, ImportedCategoryDetails> = emptyMap(),
) {
    companion object {
        private const val MAX_BYTES = 16 * 1024 * 1024
        internal const val MAX_BOOKS = 25_000

        internal fun readText(input: InputStream): String {
            val bytes = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(bytes.size() + count <= MAX_BYTES) { "Choose a file smaller than 16 MiB." }
                bytes.write(buffer, 0, count)
            }
            return Charsets.UTF_8
                .newDecoder()
                .decode(
                    ByteBuffer.wrap(bytes.toByteArray()),
                ).toString()
                .removePrefix("\uFEFF")
        }

        fun parse(input: InputStream): ReadingImportFile {
            val text = readText(input)
            val file = if (text.trimStart().startsWith("{")) profile(text) else parseCatalogCsv(text)
            require(file.books.size <= MAX_BOOKS) { "Import up to 25,000 books at a time." }
            return file.copy(books = file.books.distinct())
        }
    }
}

private val validHash = Regex("[a-f0-9]{64}")
private const val MAX_POSITION = 1_000_000_000.0

private fun profile(text: String): ReadingImportFile {
    val json = Json.parseToJsonElement(text).jsonObject
    require(json["schemaVersion"] == JsonPrimitive(1)) { "Unsupported Reading Profile version." }
    require("books" in json || "categories" in json) { "Include books or categories in the file." }
    val entries = json.array("books")
    require(entries.size <= ReadingImportFile.MAX_BOOKS) { "Import up to 25,000 books at a time." }
    val skipped = mutableListOf<ImportIssue>()
    val emptyCategories = mutableSetOf<String>()
    val categoryDetails = mutableMapOf<String, ImportedCategoryDetails>()
    val categories = profileCategories(json.array("categories"), skipped, emptyCategories, categoryDetails)
    val books =
        entries.mapIndexedNotNull { index, entry ->
            readEntry({ skipped += ImportIssue("book ${index + 1}", entry.text("title"), it) }) {
                profileBook(entry as? JsonObject ?: unreadable("This entry is not a book."), categories)
            }
        }
    val listed = entries.mapNotNull { it.text("contentHash")?.lowercase() }.toSet()
    val referenced =
        categories.filterKeys { it !in listed }.map { (hash, names) ->
            ImportBook(hash, emptyList(), hash = hash, categories = names)
        }
    val notes =
        buildSet {
            if (books.isNotEmpty()) add("Session totals, reading positions and reader settings stay local.")
            if (entries.any { !((it as? JsonObject)?.get("annotations") as? JsonArray).isNullOrEmpty() }) {
                add(
                    "Only anchored notes and highlights from the identical file can be restored.",
                )
            }
            if (categories.isNotEmpty()) {
                add(
                    "Categories can include types, ratings and ordered memberships.",
                )
            }
        }
    return ReadingImportFile("Reading Profile", books + referenced, notes, skipped, emptyCategories, categoryDetails)
}

/** Maps each book hash to its category names and positions. A malformed category or member is skipped alone. */
private fun profileCategories(
    values: JsonArray,
    skipped: MutableList<ImportIssue>,
    emptyCategories: MutableSet<String>,
    details: MutableMap<String, ImportedCategoryDetails>,
): Map<String, Map<String, Double?>> {
    val categories = mutableMapOf<String, MutableMap<String, Double?>>()
    values.forEachIndexed { index, value ->
        val name = value.text("name")
        val skip: (String) -> Unit = { skipped += ImportIssue("category ${index + 1}", name, it) }
        val entries = readEntry(skip) { categoryMembers(value) } ?: return@forEachIndexed
        val categoryName = requireNotNull(name)
        readEntry(skip) { categoryDetails(value.jsonObject) }?.let { details[categoryName] = it }
        if (entries.isEmpty()) emptyCategories += categoryName
        for ((offset, entry) in entries.withIndex()) {
            val member = readEntry(skip) { categoryMember(entry) }
            if (member !=
                null
            ) {
                categories.getOrPut(member.first) { mutableMapOf() }[name.orEmpty()] =
                    member.second ?: (offset + 1).toDouble()
            }
        }
    }
    return categories
}

private fun categoryMembers(category: JsonElement): JsonArray {
    val name = category.text("name")
    requireReadable(!name.isNullOrBlank() && name.length <= ImportBook.CATEGORY_LIMIT) {
        "Missing or invalid category name."
    }
    return readPart("Invalid category member list.") { category.jsonObject.array("members") }
}

private fun categoryMember(member: JsonElement): Pair<String, Double?> {
    val hash = member.text("contentHash") ?: unreadable("A category member has no book hash.")
    val position =
        readPart("Invalid category position.") {
            (member as? JsonObject)
                ?.get("position")
                ?.takeUnless { it == JsonNull }
                ?.jsonPrimitive
                ?.double
        }
    requireReadable(position == null || (position.isFinite() && kotlin.math.abs(position) <= MAX_POSITION)) {
        "Invalid category position."
    }
    requireReadable(validHash.matches(hash.lowercase())) { "Invalid category member hash." }
    return hash.lowercase() to position
}

private fun profileBook(
    json: JsonObject,
    categories: Map<String, Map<String, Double?>>,
): ImportBook {
    val hash = json.string("contentHash")?.lowercase()
    requireReadable(hash == null || validHash.matches(hash)) { "Invalid book content hash." }
    val ids = json.identifiers()
    val edition =
        readPart("Invalid edition match.") { json["editionMatch"]?.jsonObject }?.takeIf { match ->
            match.portableIds().filter { it.kind == "edition" }.all(ids::admitsLegacy)
        }
    val attempts =
        readPart("Invalid read-through.") {
            json.array("readThroughs").map { row ->
                val value = row.jsonObject
                ImportedAttempt(
                    Instant.parse(value.getValue("startedAt").jsonPrimitive.content),
                    value.string("endedAt")?.let(Instant::parse),
                    ReadThroughOutcome.valueOf(value.getValue("outcome").jsonPrimitive.content),
                    value.rating("rating"),
                )
            }
        }
    val override = readPart("Invalid rating.") { json.rating("ratingOverride") }
    return ImportBook(
        title = json.string("title") ?: hash ?: unreadable("Include a book title or content hash."),
        authors =
            readPart("Invalid author list.") {
                json.array("authors").map {
                    require(it.jsonPrimitive.isString)
                    it.jsonPrimitive.content
                }
            },
        identifiers = (ids + edition.portableIds().filter(ids::admitsLegacy)).distinct(),
        credits = json.credits(),
        authorCreditsHidden =
            readPart("Invalid hidden author credits.") {
                json["authorCreditsHidden"]?.jsonPrimitive?.boolean ?: false
            },
        hash = hash,
        format =
            readPart("Unknown book format.") {
                json.string("format")?.takeIf { json.string("title") != null }?.let(BookFormat::valueOf)
            },
        edition = edition?.takeIf { it.string("provider") == "openlibrary" }?.string("editionId"),
        isbns = listOfNotNull(edition?.string("isbn10"), edition?.string("isbn13")).filter(ids::admitsIsbn).toSet(),
        rating = override ?: readPart("Invalid rating.") { json.rating("rating") },
        favorite = readPart("Invalid favorite value.") { json["favorite"]?.jsonPrimitive?.boolean },
        review = json.string("review"),
        attempts = attempts,
        categories = categories[hash].orEmpty(),
        state = readPart("Unknown reading state.") { json.string("state")?.let(BookState::valueOf) },
        explicitRating = override != null || attempts.none { it.rating != null },
        annotations =
            readPart("Invalid annotation.") {
                json.array("annotations").mapNotNull { AnnotationAnchors.parse(org.json.JSONObject(it.toString())) }
            },
    )
}

private fun JsonElement.text(key: String): String? =
    ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun JsonObject.array(key: String): JsonArray = get(key)?.jsonArray ?: JsonArray(emptyList())

internal fun JsonObject.string(key: String): String? =
    get(key)?.takeUnless { it == JsonNull }?.jsonPrimitive?.let {
        requireReadable(it.isString) { "Invalid $key in profile." }
        it.content
    }

internal fun JsonObject.rating(key: String) =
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
