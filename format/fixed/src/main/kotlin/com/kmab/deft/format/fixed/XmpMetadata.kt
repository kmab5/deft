package com.kmab.deft.format.fixed

import android.util.Xml
import com.kmab.deft.core.model.ExtractedMetadata
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.StringReader

internal fun xmpMetadata(xml: String): ExtractedMetadata {
    if (xml.isBlank()) return ExtractedMetadata.EMPTY
    val fields = mutableMapOf<String, MutableList<String>>()
    val parser = Xml.newPullParser()
    try {
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(xml))
        var property: String? = null
        var propertyDepth = 0
        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            when (parser.nextToken()) {
                XmlPullParser.DOCDECL -> return ExtractedMetadata.EMPTY
                XmlPullParser.START_TAG -> {
                    if (parser.namespace == DUBLIN_CORE || parser.namespace == XMP) {
                        property = parser.name
                        propertyDepth = parser.depth
                    }
                    for (index in 0 until parser.attributeCount) {
                        if (parser.getAttributeNamespace(index) == DUBLIN_CORE ||
                            parser.getAttributeNamespace(index) == XMP
                        ) {
                            fields
                                .getOrPut(
                                    parser.getAttributeName(index),
                                ) { mutableListOf() }
                                .add(parser.getAttributeValue(index))
                        }
                    }
                }
                XmlPullParser.END_TAG -> if (parser.depth == propertyDepth) property = null
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                    val name = property
                    val value = parser.text.trim()
                    if (name != null && value.isNotEmpty()) fields.getOrPut(name) { mutableListOf() }.add(value)
                }
            }
        }
    } catch (_: XmlPullParserException) {
        return ExtractedMetadata.EMPTY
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

private const val DUBLIN_CORE = "http://purl.org/dc/elements/1.1/"
private const val XMP = "http://ns.adobe.com/xap/1.0/"
private val ISBN10 = Regex("[0-9]{9}[0-9Xx]")
private val ISBN13 = Regex("97[89][0-9]{10}")
