package com.kmab.deft.data.exchange

import com.kmab.deft.core.database.entity.ImportUndoEntity
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

internal data class UndoPreview(
    val id: Long,
    val batch: String,
    val group: String,
    val book: String,
    val imported: String,
    val restore: String,
)

internal fun ImportUndoEntity.preview(
    names: Map<Long, String>,
    fileTitle: String,
    fileAuthors: List<String>,
): UndoPreview {
    fun describe(value: JsonElement): String =
        when (field) {
            TITLE -> if (value == JsonNull) "$fileTitle (file title)" else value.jsonPrimitive.content
            AUTHORS ->
                if (value == JsonNull) {
                    fileAuthors.joinToString().ifEmpty { "No authors" } + " (file credits)"
                } else {
                    value.jsonArray
                        .joinToString {
                            names[it.jsonPrimitive.long] ?: "Unavailable author"
                        }.ifEmpty { "No authors" }
                }
            else ->
                if (value == JsonNull) {
                    "No linked edition"
                } else {
                    val edition = value.jsonObject
                    listOf("canonicalTitle", "editionId", "workId", "isbn10", "isbn13")
                        .mapNotNull {
                            edition[it]?.jsonPrimitive?.content?.takeIf(String::isNotBlank)
                        }.joinToString(" · ")
                }
        }
    val group =
        when (field) {
            TITLE -> "Titles"
            AUTHORS -> "Author credits"
            else -> "Edition matches"
        }
    return UndoPreview(
        id,
        batch,
        group,
        label,
        describe(Json.parseToJsonElement(applied)),
        describe(Json.parseToJsonElement(previous)),
    )
}
