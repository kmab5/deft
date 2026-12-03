package com.kmab.deft.format.fixed

import android.util.Xml
import com.kmab.deft.core.model.ExtractedMetadata
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.StringReader

internal fun xmpMetadata(xml: String): ExtractedMetadata {
    val fields =
        try {
            if (xml.isBlank()) emptyMap() else xmpFields(xml)
        } catch (_: XmlPullParserException) {
            emptyMap()
        }
    val identifiers = fields["identifier"].orEmpty().map { it.removePrefix("urn:isbn:").replace("-", "") }
    return ExtractedMetadata.EMPTY.copy(
        title = fields["title"]?.firstOrNull(),
        authors = fields["creator"].orEmpty().distinct(),
        publisher = fields["publisher"]?.firstOrNull(),
        language = fields["language"]?.firstOrNull(),
        description = fields["description"]?.firstOrNull(),
        publishedDate = (fields["date"] ?: fields["CreateDate"])?.firstOrNull(),
        isbn10 = identifiers.firstOrNull { ISBN10.matches(it) },
        isbn13 = identifiers.firstOrNull { ISBN13.matches(it) },
    )
}

private fun xmpFields(xml: String): Map<String, List<String>> {
    val fields = mutableMapOf<String, MutableList<String>>()
    val parser = Xml.newPullParser()
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
    parser.setInput(StringReader(xml))
    var property: String? = null
    var propertyDepth = 0
    while (parser.eventType != XmlPullParser.END_DOCUMENT) {
        when (parser.nextToken()) {
            XmlPullParser.DOCDECL -> return emptyMap()
            XmlPullParser.START_TAG -> {
                if (parser.namespace in XMP_NAMESPACES) {
                    property = parser.name
                    propertyDepth = parser.depth
                }
                fields.readAttributes(parser)
            }
            XmlPullParser.END_TAG -> if (parser.depth == propertyDepth) property = null
            XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                val value = parser.text.trim()
                property?.takeIf { value.isNotEmpty() }?.let { fields.getOrPut(it) { mutableListOf() }.add(value) }
            }
        }
    }
    return fields
}

private fun MutableMap<String, MutableList<String>>.readAttributes(parser: XmlPullParser) {
    for (index in 0 until parser.attributeCount) {
        if (parser.getAttributeNamespace(index) in XMP_NAMESPACES) {
            getOrPut(parser.getAttributeName(index)) { mutableListOf() }.add(parser.getAttributeValue(index))
        }
    }
}

private val XMP_NAMESPACES = setOf("http://purl.org/dc/elements/1.1/", "http://ns.adobe.com/xap/1.0/")
private val ISBN10 = Regex("[0-9]{9}[0-9Xx]")
private val ISBN13 = Regex("97[89][0-9]{10}")
