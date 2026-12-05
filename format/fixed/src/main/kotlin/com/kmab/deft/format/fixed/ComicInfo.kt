package com.kmab.deft.format.fixed

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

private const val MAX_COMIC_METADATA = 1_048_576L

internal fun comicInfo(
    archive: ZipFile,
    entry: ZipEntry,
): Map<String, String> {
    if (entry.size !in 1..MAX_COMIC_METADATA) return emptyMap()
    return try {
        archive.getInputStream(entry).use { input ->
            val parser = Xml.newPullParser()
            parser.setInput(input, null)
            readFields(parser)
        }
    } catch (_: XmlPullParserException) {
        emptyMap()
    } catch (_: IOException) {
        emptyMap()
    }
}

private fun readFields(parser: XmlPullParser): Map<String, String> =
    buildMap {
        var field: String? = null
        val value = StringBuilder()
        while (parser.nextToken() != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.DOCDECL -> throw XmlPullParserException("Unsupported DTD")
                XmlPullParser.START_TAG ->
                    if (parser.depth == 2) {
                        field = parser.name
                        value.clear()
                    }
                XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF ->
                    if (field != null && parser.depth == 2) value.append(parser.text.orEmpty())
                XmlPullParser.END_TAG ->
                    if (parser.depth == 2) {
                        val text = value.toString().trim()
                        if (text.isNotEmpty()) put(parser.name, text)
                        field = null
                    }
            }
        }
    }

/** Compare numeric runs by magnitude, including page names too long for a Long. */
@Suppress("ReturnCount") // Return as soon as the first differing path run is resolved.
internal fun naturalPageOrder(
    first: String,
    second: String,
): Int {
    var a = 0
    var b = 0
    while (a < first.length && b < second.length) {
        if (first[a] in '0'..'9' && second[b] in '0'..'9') {
            val startA = a
            val startB = b
            while (a < first.length && first[a] in '0'..'9') a++
            while (b < second.length && second[b] in '0'..'9') b++
            val digitsA = first.substring(startA, a).trimStart('0')
            val digitsB = second.substring(startB, b).trimStart('0')
            val numeric = digitsA.length.compareTo(digitsB.length).takeIf { it != 0 } ?: digitsA.compareTo(digitsB)
            if (numeric != 0) return numeric
        } else {
            val order = first[a++].lowercaseChar().compareTo(second[b++].lowercaseChar())
            if (order != 0) return order
        }
    }
    return (first.length - a).compareTo(second.length - b).takeIf { it != 0 } ?: first.compareTo(second)
}
