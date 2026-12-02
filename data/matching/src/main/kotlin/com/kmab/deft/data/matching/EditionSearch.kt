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
) {
    fun automatic(local: Lookup): Edition? {
        val candidate = editions.singleOrNull() ?: return null
        val authorAgrees = local.author.isNullOrBlank() || candidate.authors.any { key(it) == key(local.author) }
        val exact = local.isbn != null && local.isbn in candidate.isbns
        return candidate.takeIf { complete && exact && key(local.title) == key(candidate.title) && authorAgrees }
    }

    private fun key(value: String): String =
        Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFKD).filter { it.isLetterOrDigit() }
}

internal fun parseSearch(body: String): SearchResult {
    val root = JSONObject(body)
    val docs = root.getJSONArray("docs")
    val editions =
        List(docs.length()) { index ->
            val doc = docs.getJSONObject(index)
            val id = doc.getString("key").substringAfterLast('/')
            val workId = doc.getJSONArray("work_key").getString(0).substringAfterLast('/')
            require(Regex("OL[0-9]+M").matches(id) && Regex("OL[0-9]+W").matches(workId))
            Edition(
                id,
                workId,
                doc.getString("title"),
                doc.optJSONArray("author_name")?.strings().orEmpty(),
                doc.optJSONArray("isbn")?.strings().orEmpty(),
                doc.optJSONArray("publish_date")?.optString(0),
                doc.optLong("cover_i").takeIf { it > 0 },
            )
        }
    val complete = root.getInt("numFound") == docs.length() && root.optBoolean("numFoundExact", true)
    return SearchResult(editions.distinctBy { it.id }, complete)
}
