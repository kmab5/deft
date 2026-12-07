package com.kmab.deft.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.InputStream

interface TxtBookConverter : BookConverter {
    fun convert(
        input: InputStream,
        fileName: String,
        out: File,
        options: TxtOptions,
    )

    override fun convert(
        input: InputStream,
        fileName: String,
        out: File,
    ) = convert(input, fileName, out, TxtOptions())
}

data class TxtOptions(
    val encoding: String? = null,
    val joinWrappedLines: Boolean = false,
) {
    init {
        require(encoding == null || encoding in encodings) { "Unknown text encoding" }
    }

    val variant: String
        get() =
            if (encoding == null &&
                !joinWrappedLines
            ) {
                ""
            } else {
                "${encoding ?: "auto"}-${if (joinWrappedLines) 1 else 0}"
            }

    fun toJson(existing: String?): String {
        val root = existing?.let { Json.parseToJsonElement(it).jsonObject }.orEmpty()
        val preferences =
            buildJsonObject {
                encoding?.let { put("encoding", JsonPrimitive(it)) }
                put("joinWrappedLines", JsonPrimitive(joinWrappedLines))
            }
        return JsonObject(root + ("txt" to preferences)).toString()
    }

    companion object {
        val encodings =
            listOf(
                "UTF-8",
                "UTF-16LE",
                "UTF-16BE",
                "windows-1252",
                "windows-1250",
                "windows-1251",
                "windows-1253",
                "windows-1254",
                "windows-1255",
                "windows-1256",
                "windows-1257",
                "ISO-8859-1",
                "ISO-8859-2",
                "KOI8-R",
                "Shift_JIS",
                "EUC-JP",
                "GB18030",
                "Big5",
                "EUC-KR",
            )

        fun fromJson(json: String?): TxtOptions {
            val settings =
                json?.let { Json.parseToJsonElement(it).jsonObject["txt"]?.jsonObject } ?: return TxtOptions()
            val encoding =
                settings["encoding"]?.takeUnless { it == JsonNull }?.jsonPrimitive?.let {
                    require(it.isString) { "Invalid text encoding" }
                    it.content
                }
            val joined =
                settings["joinWrappedLines"]?.jsonPrimitive?.let {
                    require(!it.isString) { "Invalid text wrap preference" }
                    it.boolean
                } ?: false
            return TxtOptions(encoding, joined)
        }
    }
}
