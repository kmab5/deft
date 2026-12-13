package com.kmab.deft.data.exchange

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal data class RevisionChange(
    val key: String,
    val field: String,
    val label: String,
    val original: JsonElement?,
    val local: JsonElement,
    val incoming: JsonElement,
    val conflict: Boolean,
) {
    val group: String get() =
        when {
            this.field != EDITION -> this.field
            incoming == JsonNull -> "clear edition"
            local == JsonNull -> "add edition"
            else -> "replace edition"
        }
}

internal const val CATEGORY = "category"

internal data class RevisionReview(
    val original: ProfileRevision?,
    val edited: ProfileRevision,
    val changes: List<RevisionChange>,
    val issues: List<String>,
)

internal fun revisionReview(
    original: ProfileRevision?,
    edited: ProfileRevision,
    local: ProfileRevision,
): RevisionReview {
    val changes = mutableListOf<RevisionChange>()
    val issues = (edited.issues + original?.issues.orEmpty()).toMutableList()
    edited.books.forEach { (hash, row) ->
        val current = local.books[hash]
        if (current == null) {
            issues += "Missing exact file · " + (row[TITLE]?.jsonPrimitive?.content ?: hash)
        } else if (hash !in original?.invalidBooks.orEmpty()) {
            changes += bookChanges(hash, row, original?.books?.get(hash), current)
        }
    }
    changes += categoryChanges(original, edited, local, issues)
    return RevisionReview(original, edited, changes, issues)
}

private fun bookChanges(
    hash: String,
    row: JsonObject,
    before: JsonObject?,
    current: JsonObject,
): List<RevisionChange> =
    listOf(TITLE, AUTHORS, EDITION).mapNotNull { field ->
        val base = before?.get(field)
        val wanted = row[field] ?: if (field == EDITION && base != null) JsonNull else return@mapNotNull null
        val now = current[field] ?: JsonNull
        if (now == wanted || (before != null && base == wanted)) return@mapNotNull null
        val conflict = before != null && now != (base ?: JsonNull)
        RevisionChange(hash, field, current.getValue(TITLE).jsonPrimitive.content, base, now, wanted, conflict)
    }

private fun categoryChanges(
    original: ProfileRevision?,
    edited: ProfileRevision,
    local: ProfileRevision,
    issues: MutableList<String>,
): List<RevisionChange> {
    val names = local.categories.keys.groupBy(String::lowercase)
    val editedNames =
        edited.categories.keys
            .groupingBy(String::lowercase)
            .eachCount()
    return edited.categories.mapNotNull { (name, wanted) ->
        val matching = names[name.lowercase()].orEmpty()
        val ambiguous = matching.size > 1 || editedNames[name.lowercase()] != 1
        val localName = matching.singleOrNull() ?: name
        val missing = unresolvedMembers(wanted, local.categories[localName], local.books.keys)
        val invalid = name in original?.invalidCategories.orEmpty() || name.lowercase() in local.invalidCategories
        if (ambiguous || invalid || missing.isNotEmpty()) {
            issues +=
                "$name · " +
                if (missing.isEmpty()) "Ambiguous or invalid category." else "${missing.size} unresolved members."
            return@mapNotNull null
        }
        categoryChange(
            localName,
            wanted,
            local.categories[localName],
            original?.categories?.get(name),
            original != null,
        )
    }
}

private fun categoryChange(
    name: String,
    wanted: JsonObject,
    current: JsonObject?,
    base: JsonObject?,
    comparing: Boolean,
): RevisionChange? {
    val updates = wanted.filter { (key, value) -> base?.get(key) != value && current?.get(key) != value }
    if (updates.isEmpty() && (current != null || base != null)) return null
    val existenceChanged = comparing && (current == null) != (base == null)
    val changed = base != null && updates.keys.any { current?.get(it) != base[it] }
    return RevisionChange(
        name,
        CATEGORY,
        name,
        base,
        current ?: JsonNull,
        JsonObject(updates),
        existenceChanged || changed,
    )
}

private fun unresolvedMembers(
    wanted: JsonObject,
    current: JsonObject?,
    known: Set<String>,
): Set<String> {
    val incoming = wanted[MEMBERS]?.jsonObject ?: return emptySet()
    return (
        current
            ?.get(MEMBERS)
            ?.jsonObject
            ?.keys
            .orEmpty() + incoming.keys
    ) - known
}

internal fun membershipImpact(changes: List<RevisionChange>): String {
    var creates = 0
    var adds = 0
    var removes = 0
    var moves = 0
    for (change in changes) {
        if (change.local == JsonNull) creates++
        val incoming = change.incoming.jsonObject[MEMBERS]?.jsonObject ?: continue
        val current = (change.local as? JsonObject)?.get(MEMBERS)?.jsonObject.orEmpty()
        adds += incoming.keys.count { it !in current }
        removes += current.keys.count { it !in incoming }
        moves += current.keys.count { it in incoming && current[it] != incoming[it] }
    }
    return "$creates new categories · $adds memberships added · $removes removed · $moves moved"
}
