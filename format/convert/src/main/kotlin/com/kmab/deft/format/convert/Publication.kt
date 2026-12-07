package com.kmab.deft.format.convert

import com.kmab.deft.core.model.ExtractedMetadata
import com.kmab.deft.core.model.MetadataException
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val ARCHIVE_TIMESTAMP = 946684800000L

private val illegalXml = Regex("[^\\u0009\\u000A\\u000D\\u0020-\\uD7FF\\uE000-\\uFFFD\\x{10000}-\\x{10FFFF}]")

internal fun String.xml(): String =
    replace(illegalXml, "")
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

internal fun chapterPath(index: Int) = "chapter-${index + 1}.xhtml"

internal data class ContentsSection(
    val anchor: String,
    val title: String,
    val children: List<ContentsSection>,
)

private fun List<ContentsSection>.toNavigation(page: String): String =
    if (isEmpty()) {
        ""
    } else {
        joinToString("", "<ol>", "</ol>") { section ->
            val link = """<a href="$page#${section.anchor}">${section.title.xml()}</a>"""
            "<li>$link${section.children.toNavigation(page)}</li>"
        }
    }

internal class Publication(
    private val zip: ZipOutputStream,
    private val metadata: ExtractedMetadata,
) {
    private var pageCount = 0
    private val navigation = mutableListOf<String>()
    private val assets = StringBuilder()
    private val digest = MessageDigest.getInstance("SHA-256")
    private val language = metadata.language ?: "und"

    private fun put(
        path: String,
        bytes: ByteArray,
        stored: Boolean = false,
    ) {
        zip.putNextEntry(
            ZipEntry(path).apply {
                time = ARCHIVE_TIMESTAMP
                if (stored) {
                    method = ZipEntry.STORED
                    size = bytes.size.toLong()
                    crc = CRC32().apply { update(bytes) }.value
                }
            },
        )
        zip.write(bytes)
        zip.closeEntry()
        digest.update(bytes)
    }

    fun start() {
        put("mimetype", "application/epub+zip".toByteArray(), stored = true)
        put(
            "META-INF/container.xml",
            """<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                <rootfiles><rootfile full-path="EPUB/package.opf" media-type="application/oebps-package+xml"/>
                </rootfiles></container>""".toByteArray(),
        )
    }

    private fun page(
        title: String,
        body: String,
    ) = """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"
            xml:lang="${language.xml()}">
            <head><title>${title.xml()}</title></head><body>$body</body></html>"""

    fun chapter(
        title: String,
        html: String,
        sections: List<ContentsSection> = emptyList(),
        includeInContents: Boolean = true,
    ) {
        val page = chapterPath(pageCount++)
        put("EPUB/$page", page(title, html).toByteArray())
        if (!includeInContents) return
        val nested = sections.toNavigation(page)
        navigation += """<li><a href="$page">${title.xml()}</a>$nested</li>"""
    }

    fun image(
        path: String,
        type: String,
        bytes: ByteArray,
        cover: Boolean,
    ) {
        val property = if (cover) """ properties="cover-image"""" else ""
        assets.append("""<item id="${path.substringBefore('.')}" href="$path" media-type="$type"$property/>""")
        put("EPUB/$path", bytes)
    }

    fun finish() {
        if (navigation.isEmpty()) throw MetadataException("The book contains no readable chapters")
        val nav = navigation.joinToString("")
        put(
            "EPUB/nav.xhtml",
            page("Contents", """<nav epub:type="toc"><h1>Contents</h1><ol>$nav</ol></nav>""").toByteArray(),
        )
        val properties =
            buildString {
                append("<dc:title>${metadata.title.orEmpty().xml()}</dc:title>")
                append("<dc:language>${language.xml()}</dc:language>")
                metadata.authors.forEach { append("<dc:creator>${it.xml()}</dc:creator>") }
                metadata.description?.let { append("<dc:description>${it.xml()}</dc:description>") }
                metadata.publisher?.let { append("<dc:publisher>${it.xml()}</dc:publisher>") }
                metadata.publishedDate?.let { append("<dc:date>${it.xml()}</dc:date>") }
                metadata.seriesName?.let {
                    append(
                        """<meta property="belongs-to-collection" id="series">${it.xml()}</meta>
                        <meta refines="#series" property="collection-type">series</meta>""",
                    )
                    metadata.seriesIndex?.let { position ->
                        append("""<meta refines="#series" property="group-position">$position</meta>""")
                    }
                }
            }
        val id = UUID.nameUUIDFromBytes(digest.digest(properties.toByteArray()))
        val items =
            (0 until pageCount).joinToString("") {
                """<item id="c$it" href="${chapterPath(it)}" media-type="application/xhtml+xml"/>"""
            }
        val spine = (0 until pageCount).joinToString("") { """<itemref idref="c$it"/>""" }
        val packageXml =
            """<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
                <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:identifier id="uid">urn:uuid:$id</dc:identifier>$properties
                    <meta property="dcterms:modified">2000-01-01T00:00:00Z</meta>
                </metadata>
                <manifest><item id="nav" properties="nav" href="nav.xhtml" media-type="application/xhtml+xml"/>
                    $items$assets
                </manifest>
                <spine>$spine</spine>
            </package>"""
        put("EPUB/package.opf", packageXml.toByteArray())
    }
}

internal fun writePublication(
    out: File,
    metadata: ExtractedMetadata,
    content: Publication.() -> Unit,
) {
    ZipOutputStream(out.outputStream().buffered()).use { zip ->
        Publication(zip, metadata).apply {
            start()
            content()
            finish()
        }
    }
}
