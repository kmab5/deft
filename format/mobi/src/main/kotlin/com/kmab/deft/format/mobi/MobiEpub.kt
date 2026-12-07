package com.kmab.deft.format.mobi

import com.kmab.deft.core.model.MetadataException
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Entities
import org.jsoup.parser.Parser
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** libmobi reconstructs the original links, spine and NCX. Upgrade that package to EPUB 3. */
internal class MobiEpub(
    private val archive: ZipOutputStream,
    private val title: String,
    private val staging: File,
) {
    private var opf: Document? = null
    private var ncx: Document? = null
    private var ncxName: String? = null
    private val ncxLinks = mutableMapOf<Element, Element>()
    private val markup = mutableListOf<String>()

    init {
        val type = "application/epub+zip".toByteArray()
        val first =
            ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = type.size.toLong()
                crc = CRC32().apply { update(type) }.value
            }
        write(first, type)
        val container =
            """<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0"><rootfiles>""" +
                """<rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>""" +
                "</rootfiles></container>"
        write(ZipEntry("META-INF/container.xml"), container.toByteArray())
    }

    /** Called by JNI once per generated resource, using names assigned by libmobi. */
    fun part(
        name: String,
        bytes: ByteArray,
    ) {
        when {
            name == "content.opf" -> opf = xml(bytes)
            name.endsWith(".ncx") -> {
                ncx = xml(bytes)
                ncxName = name
            }
            name.endsWith(".html") || name.endsWith(".xhtml") -> {
                staging.resolve(name).writeBytes(bytes)
                markup += name
            }
            else -> resource(name, bytes)
        }
    }

    @Suppress("ThrowsCount") // Each missing section identifies a different malformed publication.
    fun finish() {
        val pkg = opf ?: throw MetadataException("The Kindle book has no reading order.")
        val manifest = pkg.selectFirst("manifest") ?: throw MetadataException("Missing Kindle manifest.")
        val items = manifest.children().associateBy { it.id() }
        val readingOrder = pkg.select("spine > itemref").mapNotNull { items[it.attr("idref")]?.attr("href") }
        if (readingOrder.isEmpty()) throw MetadataException("The Kindle book has no readable chapters.")
        val nav =
            Jsoup.parse(
                """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">""" +
                    """<head><title>Contents</title></head><body><nav epub:type="toc"><ol/></nav></body></html>""",
                "",
                Parser.xmlParser(),
            )
        val list = nav.selectFirst("ol")!!
        ncx?.selectFirst("navMap")?.let { appendNavigation(it, list) }
        val chapters = KindleChapters(staging, title)
        val missingOutline = list.select("a").size <= 1
        for (name in markup) {
            val sections = chapters.prepare(name, list, missingOutline && name in readingOrder)
            extendSpine(name, sections, pkg, items)
        }
        chapters.write { path, doc -> resource(path, serialize(doc)) }
        for (a in list.select("a")) a.attr("href", chapters.destination("", a.attr("href")))
        ncx?.let { index ->
            ncxLinks.forEach { (content, anchor) -> content.attr("src", anchor.attr("href")) }
            resource(requireNotNull(ncxName), serialize(index))
        }
        pkg.selectFirst("package")!!.attr("version", "3.0")
        val metadata = pkg.selectFirst("metadata") ?: throw MetadataException("Missing Kindle package metadata.")
        val cover = metadata.selectFirst("meta[name=cover]")?.attr("content")
        items[cover]?.attr("properties", "cover-image")
        metadata.appendElement("meta").attr("property", "dcterms:modified").text("1970-01-01T00:00:00Z")
        manifest
            .appendElement("item")
            .attr("id", "deft-nav")
            .attr("href", "nav.xhtml")
            .attr("properties", "nav")
            .attr("media-type", "application/xhtml+xml")
        resource("nav.xhtml", serialize(nav))
        resource("content.opf", serialize(pkg))
    }

    private fun extendSpine(
        name: String,
        sections: List<String>,
        pkg: Document,
        items: Map<String, Element>,
    ) {
        val item = items.values.firstOrNull { it.attr("href") == name } ?: return
        val ref = pkg.select("spine > itemref").firstOrNull { it.attr("idref") == item.id() } ?: return
        sections.drop(1).asReversed().forEach { path ->
            val id = path.substringBeforeLast('.')
            item.after(item.clone().attr("id", id).attr("href", path))
            ref.after(ref.clone().attr("idref", id))
        }
    }

    private fun appendNavigation(
        parent: Element,
        list: Element,
    ) {
        for (point in parent.children().filter { it.normalName() == "navpoint" }) {
            val content = point.children().firstOrNull { it.normalName() == "content" } ?: continue
            val label =
                point
                    .children()
                    .firstOrNull { it.normalName() == "navlabel" }
                    ?.text()
                    .orEmpty()
            val item = list.appendElement("li")
            val anchor = item.appendElement("a").attr("href", content.attr("src"))
            anchor.text(Parser.unescapeEntities(label, false).ifBlank { title })
            ncxLinks[content] = anchor
            if (point.children().any { it.normalName() == "navpoint" }) {
                appendNavigation(
                    point,
                    item.appendElement("ol"),
                )
            }
        }
    }

    private fun xml(bytes: ByteArray) = Jsoup.parse(bytes.toString(Charsets.UTF_8), "", Parser.xmlParser())

    private fun serialize(document: Document): ByteArray {
        document.childNodes().filterIsInstance<org.jsoup.nodes.DocumentType>().forEach { it.remove() }
        document
            .outputSettings()
            .syntax(
                Document.OutputSettings.Syntax.xml,
            ).escapeMode(Entities.EscapeMode.xhtml)
            .prettyPrint(false)
        return document.outerHtml().toByteArray()
    }

    private fun resource(
        name: String,
        bytes: ByteArray,
    ) = write(ZipEntry("OEBPS/$name"), bytes)

    private fun write(
        entry: ZipEntry,
        bytes: ByteArray,
    ) {
        entry.time = ZIP_EPOCH
        archive.putNextEntry(entry)
        archive.write(bytes)
        archive.closeEntry()
    }
}

private const val ZIP_EPOCH = 315532800000L
