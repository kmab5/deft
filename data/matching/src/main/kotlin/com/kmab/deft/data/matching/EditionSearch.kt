package com.kmab.deft.data.matching

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

internal data class Lookup(
    val title: String,
    val author: String?,
    val isbn: String?,
)

internal data class Edition(
    val id: String,
    val work: String,
    val title: String,
    val authors: List<String>,
    val isbns: List<String>,
    val year: String?,
    val cover: Long?,
) {
    fun identifiers(preferred: String?): Pair<String?, String?> {
        val isbn13s = isbns.filter { it.matches(Regex("[0-9]{13}")) }
        val isbn10s = isbns.filter { it.matches(Regex("[0-9]{9}[0-9X]")) }
        if (preferred != null && preferred in isbn10s) {
            return preferred to isbn13s.find { it.startsWith("978" + preferred.dropLast(1)) }
        }
        val isbn13 = isbn13s.find { it == preferred } ?: isbn13s.firstOrNull()
        val isbn10 =
            if (isbn13 == null) {
                isbn10s.firstOrNull()
            } else {
                isbn10s.find {
                    isbn13.startsWith("978" + it.dropLast(1))
                }
            }
        return isbn10 to isbn13
    }

    fun json(): JSONObject =
        JSONObject()
            .put("id", id)
            .put("work", work)
            .put("title", title)
            .put("authors", JSONArray(authors))
            .put("isbns", JSONArray(isbns))
            .put("year", year)
            .put("cover", cover)

    companion object {
        fun read(json: JSONObject) =
            Edition(
                json.getString("id"),
                json.getString("work"),
                json.getString("title"),
                json.getJSONArray("authors").strings(),
                json.getJSONArray("isbns").strings(),
                json.optString("year").ifBlank { null },
                json.optLong("cover").takeIf { it > 0 },
            )
    }
}

internal fun JSONArray.strings(): List<String> = List(length()) { getString(it) }

internal fun decodeCandidates(json: String): List<Edition> {
    val values = JSONArray(json)
    return List(values.length()) { Edition.read(values.getJSONObject(it)) }
}

internal data class SearchResult(
    val editions: List<Edition>,
    val complete: Boolean,
)

/**
 * The edition to offer first: the only candidate that carries the book's ISBN and agrees on title and author.
 * It is only a suggestion. An edition match is saved when the reader confirms it.
 */
internal fun List<Edition>.suggested(local: Lookup): Edition? {
    val isbn = local.isbn ?: return null
    val author = local.author
    return singleOrNull { edition ->
        val authorAgrees = author.isNullOrBlank() || edition.authors.any { key(it) == key(author) }
        isbn in edition.isbns && key(local.title) == key(edition.title) && authorAgrees
    }
}

private fun key(value: String): String =
    Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFKD).filter { it.isLetterOrDigit() }

internal fun parseSearch(body: String): SearchResult {
    val root = JSONObject(body)
    val docs = root.getJSONArray("docs")
    val editions = (0 until docs.length()).mapNotNull { docs.optJSONObject(it)?.edition() }
    if (docs.length() > 0 && editions.isEmpty()) throw org.json.JSONException("No identifiable editions")
    val complete =
        root.getInt("numFound") == docs.length() && editions.size == docs.length() &&
            root.optBoolean("numFoundExact", true)
    return SearchResult(editions.distinctBy { it.id }, complete)
}

private val editionKey = Regex("OL[0-9]+M")
private val workKey = Regex("OL[0-9]+W")

private fun JSONObject.textValues(field: String): List<String> =
    when (val value = opt(field)) {
        is JSONArray -> (0 until value.length()).mapNotNull { value.opt(it) as? String }
        is String -> listOf(value)
        else -> emptyList()
    }

private fun JSONObject.edition(): Edition? {
    val id = optString("key").substringAfterLast('/')
    val work = textValues("work_key").map { it.substringAfterLast('/') }.firstOrNull(workKey::matches)
    val title = (opt("title") as? String)?.takeIf(String::isNotBlank)
    return if (editionKey.matches(id) && work != null && title != null) {
        Edition(
            id,
            work,
            title,
            textValues("author_name"),
            textValues("isbn"),
            textValues("publish_date").firstOrNull(),
            optLong("cover_i").takeIf { it > 0 },
        )
    } else {
        null
    }
}
