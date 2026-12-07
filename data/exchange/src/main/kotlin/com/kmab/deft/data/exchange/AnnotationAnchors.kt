package com.kmab.deft.data.exchange

import com.kmab.deft.core.model.HighlightColor
import org.json.JSONObject
import java.net.URI
import java.security.MessageDigest
import java.time.Instant

/** A portable annotation carries only book-relative coordinates. Quotes and notes use their own privacy switches. */
internal object AnnotationAnchors {
    private val hashPattern = Regex("[0-9a-f]{64}")
    private val idPattern = Regex("[0-7][a-f0-9]{15}")
    private val selectorPattern = Regex("[-A-Za-z0-9_*:.>#() +]+")
    private const val MAX_SELECTOR = 4096
    private const val HEX_DIGITS = 16

    fun key(
        hash: String,
        id: Long,
        created: Instant,
    ): String {
        val value =
            if (id < 0) {
                id.inv()
            } else {
                val bytes =
                    MessageDigest
                        .getInstance(
                            "SHA-256",
                        ).digest("$hash/$id/${created.toEpochMilli()}".toByteArray())
                java.nio.ByteBuffer
                    .wrap(bytes)
                    .long and Long.MAX_VALUE
            }
        return value.toString(HEX_DIGITS).padStart(HEX_DIGITS, '0')
    }

    @Suppress("ReturnCount") // Discard unsupported locations before copying a single field.
    fun coordinates(locator: JSONObject): JSONObject? {
        val href = locator.optString("href")
        val uri = runCatching { URI(href) }.getOrNull() ?: return null
        val source = locator.optJSONObject("locations")
        if (!safePath(uri) || source == null) return null
        val fixed = source.has("page") && href.startsWith("page/")
        val dest = if (fixed) pageCoordinates(source, href) else rangeCoordinates(source)
        return dest?.let {
            JSONObject().put("href", href).put("locations", it).apply {
                if (!fixed) put("type", "application/xhtml+xml")
            }
        }
    }

    @Suppress("ReturnCount") // Invalid page and point coordinates cannot be restored.
    private fun pageCoordinates(source: JSONObject, href: String): JSONObject? {
        val page = source.optInt("page")
        if (page < 1 || href != "page/$page") return null
        val dest = JSONObject().put("page", page)
        if (source.has("x") || source.has("y")) {
            val x = source.optDouble("x")
            val y = source.optDouble("y")
            if (x !in 0.0..1.0 || y !in 0.0..1.0) return null
            dest.put("x", x).put("y", y)
        }
        return dest
    }

    private fun rangeCoordinates(source: JSONObject): JSONObject? {
        val range = source.optJSONObject("domRange")
        val start = point(range?.optJSONObject("start"))
        val end = point(range?.optJSONObject("end"))
        if (start == null || end == null) return null
        return JSONObject().apply {
            put("domRange", JSONObject().put("start", start).put("end", end))
            for (name in listOf("totalProgression", "progression")) {
                source.optDouble(name).takeIf { it in 0.0..1.0 }?.let { put(name, it) }
            }
            source.optInt("position").takeIf { it > 0 }?.let { put("position", it) }
            (source.opt("deftConverterVersion") as? Number)?.let { version ->
                val signed = version.toInt()
                if (signed.toDouble() == version.toDouble()) put("deftConverterVersion", signed)
            }
            if (source.optBoolean("deftPassageNeedsLocating")) put("deftPassageNeedsLocating", true)
        }
    }

    private fun safePath(uri: URI): Boolean {
        val path = uri.path ?: return false
        return uri.scheme == null && uri.authority == null && uri.query == null && uri.fragment == null &&
            path.isNotBlank() && !path.startsWith('/') && '\\' !in path && ".." !in path.split('/') &&
            path.none { it.code < ' '.code }
    }

    private fun point(value: JSONObject?): JSONObject? {
        val css = value?.optString("cssSelector").orEmpty()
        val index = value?.optInt("textNodeIndex", -1) ?: -1
        val offset = value?.optInt("charOffset", -1) ?: -1
        val validSelector = css.length <= MAX_SELECTOR && selectorPattern.matches(css)
        if (!validSelector || index < 0 || offset < 0) return null
        return JSONObject().put("cssSelector", css).put("textNodeIndex", index).put("charOffset", offset)
    }

    fun parse(annotation: JSONObject): ImportedMark? {
        val anchor = annotation.optJSONObject("anchor") ?: return null
        val hash = anchor.getString("bookHash")
        val key = anchor.getString("id")
        require(hashPattern.matches(hash) && idPattern.matches(key)) { "Invalid annotation identity." }
        val locator = requireNotNull(coordinates(anchor.getJSONObject("locator"))) { "Invalid annotation location." }
        val color = HighlightColor.valueOf(anchor.getString("color"))
        val progression = anchor.getDouble("progression")
        require(progression in 0.0..1.0) { "Invalid annotation progression." }
        val quote = annotation.optString("quote").takeIf(String::isNotBlank)
        val note = annotation.optString("note").takeIf(String::isNotBlank)
        require(quote != null || note != null) { "An annotation needs a note or quoted passage." }
        annotation.optString("chapter").takeIf(String::isNotBlank)?.let { locator.put("title", it) }
        if (locator.optJSONObject("locations")?.has("page") == true) {
            locator.put("noteId", key)
        } else {
            locator.put("deftImportAnnotation", key)
            if (quote != null) locator.put("text", JSONObject().put("highlight", quote))
        }
        return ImportedMark(
            hash,
            key,
            locator.toString(),
            note,
            quote,
            color,
            progression,
            anchor.optBoolean("underline"),
        )
    }
}

internal data class ImportedMark(
    val hash: String,
    val key: String,
    val locator: String,
    val note: String?,
    val quote: String?,
    val color: HighlightColor,
    val progression: Double,
    val underline: Boolean,
)
