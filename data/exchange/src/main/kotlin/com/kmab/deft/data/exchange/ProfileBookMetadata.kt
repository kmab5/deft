package com.kmab.deft.data.exchange

import com.kmab.deft.core.model.normalizedIdentifierValue
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.json.JSONObject

data class ProfileIdentifier(
    val provider: String,
    val kind: String,
    val scope: String,
    val value: String,
) {
    init {
        require(
            provider.isNotBlank() && kind.isNotBlank() && scope in setOf("edition", "work", "serial") &&
                value.isNotBlank(),
        )
    }

    internal fun json(): JSONObject =
        JSONObject()
            .put("provider", provider)
            .put("kind", kind)
            .put("scope", scope)
            .put("value", value)

    internal fun normalized(): ProfileIdentifier? {
        val source = provider.trim().lowercase()
        val type = kind.trim().lowercase()
        val normalized = normalizedIdentifierValue(source, type, value) ?: return null
        return copy(provider = source, kind = type, value = normalized)
    }

    internal fun sameType(other: ProfileIdentifier) =
        provider == other.provider && kind == other.kind && scope == other.scope

    internal fun matchKey(): ProfileIdentifier? {
        val id = normalized() ?: return null
        return if (id.provider == "isbn") isbnKey(id.value)?.let { id.copy(kind = "isbn", value = it) } else id
    }
}

data class ProfileCredit(
    val name: String,
    val role: String,
    val identity: String? = null,
    val platformNames: Map<String, String> = emptyMap(),
) {
    init {
        require(name.isNotBlank() && role.isNotBlank() && identity?.isBlank() != true)
        require(platformNames.all { (catalog, name) -> catalog.isNotBlank() && name.isNotBlank() })
    }

    internal fun json(): JSONObject =
        JSONObject().put("name", name).put("role", role).put("identity", identity).apply {
            if (platformNames.isNotEmpty()) put("platformNames", JSONObject(platformNames))
        }
}

private fun JsonObject.required(key: String) = requireNotNull(string(key))

internal fun JsonObject.identifiers() =
    readPart("Invalid book identifier.") {
        array("identifiers").map { it.jsonObject.profileIdentifier() }.distinct()
    }

private fun JsonObject.profileIdentifier(): ProfileIdentifier {
    val id = ProfileIdentifier(required("provider"), required("kind"), required("scope"), required("value"))
    return requireNotNull(id.normalized())
}

internal fun JsonObject.credits() =
    readPart("Invalid book credit.") {
        array("credits").map {
            with(it.jsonObject) {
                val names =
                    get("platformNames")
                        ?.jsonObject
                        ?.mapValues { (_, item) ->
                            require(item.jsonPrimitive.isString)
                            item.jsonPrimitive.content
                        }.orEmpty()
                ProfileCredit(required("name"), required("role"), string("identity"), names)
            }
        }
    }

internal fun JsonObject?.portableIds(): List<ProfileIdentifier> {
    if (this == null || string("provider") != "openlibrary") return emptyList()
    return listOfNotNull(
        string(
            "editionId",
        )?.takeIf(String::isNotBlank)?.let { ProfileIdentifier("openlibrary", "edition", "edition", it) },
        string("workId")?.takeIf(String::isNotBlank)?.let { ProfileIdentifier("openlibrary", "work", "work", it) },
        string("isbn10")?.takeIf { isbnKey(it) != null }?.let { ProfileIdentifier("isbn", "isbn10", "edition", it) },
        string("isbn13")?.takeIf { isbnKey(it) != null }?.let { ProfileIdentifier("isbn", "isbn13", "edition", it) },
    )
}

/** An editable edition identifier takes precedence over historic scan or matching evidence of the same type. */
internal fun List<ProfileIdentifier>.admitsLegacy(legacy: ProfileIdentifier): Boolean {
    val key = legacy.matchKey() ?: return none { it.sameType(legacy) }
    val comparable = mapNotNull { it.matchKey() }.filter(key::sameType)
    return comparable.isEmpty() || key in comparable
}

internal fun List<ProfileIdentifier>.admitsIsbn(value: String?): Boolean {
    if (value.isNullOrBlank()) return true
    val digits = isbnKey(value)
    return if (digits == null) {
        none { it.provider == "isbn" && it.scope == "edition" }
    } else {
        admitsLegacy(ProfileIdentifier("isbn", "isbn13", "edition", digits))
    }
}
