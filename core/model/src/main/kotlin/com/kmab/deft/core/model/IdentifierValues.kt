package com.kmab.deft.core.model

/** Normalizes known catalog formats while preserving case in opaque catalog identifiers. */
fun normalizedIdentifierValue(
    provider: String,
    kind: String,
    raw: String,
): String? {
    val value = raw.trim().takeIf { it.isNotEmpty() } ?: return null
    val key = provider.trim().lowercase() to kind.trim().lowercase()
    return when (key) {
        "isbn" to "isbn10", "isbn" to "isbn13" -> {
            val length = if (key.second == "isbn10") ISBN10_LENGTH else ISBN13_LENGTH
            value.replace("-", "").replace(" ", "").uppercase().takeIf {
                it.length == length &&
                    canonicalIsbn(it) != null
            }
        }
        "openlibrary" to "edition" -> value.uppercase().takeIf { it.matches(Regex("OL[0-9]+M")) }
        "openlibrary" to "work" -> value.uppercase().takeIf { it.matches(Regex("OL[0-9]+W")) }
        "amazon" to "asin" -> value.uppercase().takeIf { it.matches(Regex("[A-Z0-9]{10}")) }
        else -> value
    }
}

private const val ISBN10_LENGTH = 10
private const val ISBN13_LENGTH = 13
