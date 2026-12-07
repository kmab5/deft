package com.kmab.deft.format.convert

import com.kmab.deft.core.model.BookConverter
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.ExtractedMetadata
import com.kmab.deft.core.model.FilenameMetadata
import com.kmab.deft.core.model.MetadataException
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.Base64
import java.util.zip.ZipInputStream

private const val CONVERSION_REVISION = 3

object Fb2Converter : BookConverter {
    override val version = CONVERSION_REVISION
    override val formats = setOf(BookFormat.FB2)

    override fun extract(
        input: InputStream,
        fileName: String,
    ): ExtractedMetadata = parseBook(input, metadataOnly = true).metadata(fileName)

    override fun convert(
        input: InputStream,
        fileName: String,
        out: File,
    ) {
        val book = parseBook(input, metadataOnly = false)
        writePublication(out, book.metadata(fileName)) { book.publish(this, fileName) }
    }
}

private fun parseBook(
    input: InputStream,
    metadataOnly: Boolean,
): FictionBook {
    val failure =
        try {
            val stream = input.buffered()
            stream.mark(2)
            val zipped = stream.read() == 'P'.code && stream.read() == 'K'.code
            stream.reset()
            return if (zipped) readArchive(stream, metadataOnly) else readFictionBook(stream, metadataOnly)
        } catch (failure: IOException) {
            failure
        } catch (failure: XmlPullParserException) {
            failure
        } catch (failure: IllegalArgumentException) {
            failure
        }
    throw MetadataException("Could not read FictionBook", failure)
}

private fun readArchive(
    stream: InputStream,
    metadataOnly: Boolean,
): FictionBook {
    val borrowed =
        object : FilterInputStream(stream) {
            override fun close() = Unit
        }
    ZipInputStream(borrowed).use { zip ->
        val budget = XmlBudget(zip)
        val discard = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val entry = zip.nextEntry ?: throw MetadataException("Archive has no FB2 book")
            if (!entry.isDirectory && entry.name.endsWith(".fb2", ignoreCase = true)) {
                return readFictionBook(budget, metadataOnly)
            }
            while (budget.read(discard) >= 0) { /* Bound unrelated entries before the FictionBook. */ }
        }
    }
}

private const val MAX_XML_BYTES = 32 * 1024 * 1024
private const val MAX_XML_DEPTH = 128
private const val MAX_XML_NODES = 500_000

private class XmlBudget(
    input: InputStream,
) : FilterInputStream(input) {
    private var remaining = MAX_XML_BYTES

    private fun count(size: Int) {
        remaining -= size.coerceAtLeast(0)
        require(remaining >= 0) { "FictionBook exceeds the XML size limit" }
    }

    override fun read() = super.read().also { if (it >= 0) count(1) }

    override fun read(
        bytes: ByteArray,
        offset: Int,
        length: Int,
    ) = super.read(bytes, offset, length).also(::count)
}

internal class FbElement(
    val name: String,
) {
    var id: String? = null
    var href: String? = null
    var value: String? = null
    var number: String? = null
    val children = mutableListOf<Any>()

    fun elements() = children.filterIsInstance<FbElement>()

    fun child(name: String) = elements().firstOrNull { it.name == name }

    fun text(): String = children.joinToString("") { if (it is FbElement) it.text() else it.toString() }

    fun field(name: String) = child(name)?.text()?.trim()?.takeIf { it.isNotEmpty() }
}

internal fun FbElement.headingText(): String =
    elements().filter { it.name == "p" }.joinToString(" ") { it.text().trim() }.ifBlank { text().trim() }

private fun readFictionBook(
    input: InputStream,
    metadataOnly: Boolean,
): FictionBook {
    val parser =
        XmlPullParserFactory.newInstance().newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
            setInput(XmlBudget(input), null)
        }
    return FictionParser(parser, metadataOnly).read()
}

private class FictionParser(
    private val parser: XmlPullParser,
    private val metadataOnly: Boolean,
) {
    private val root = FbElement("root")
    private val book = FictionBook(root)
    private val stack = mutableListOf(root)
    private var skipped = 0
    private var nodes = 0

    fun read(): FictionBook {
        while (parser.nextToken() != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.DOCDECL -> throw MetadataException("FictionBook document declarations are unsupported")
                XmlPullParser.START_TAG -> startElement()
                XmlPullParser.END_TAG -> if (skipped > 0) skipped-- else stack.removeAt(stack.lastIndex)
                XmlPullParser.TEXT, XmlPullParser.CDSECT, XmlPullParser.ENTITY_REF -> addText()
            }
        }
        require(root.child("FictionBook") != null && stack.size == 1) { "Incomplete FictionBook" }
        return book
    }

    private fun startElement() {
        nodes++
        require(parser.depth < MAX_XML_DEPTH && nodes <= MAX_XML_NODES) { "FictionBook XML is too complex" }
        if (parser.depth == 1) {
            require(parser.name == "FictionBook" && root.children.isEmpty()) { "Expected a FictionBook document" }
        }
        if (skipped > 0 || skipElement()) {
            skipped++
            return
        }
        val node =
            FbElement(parser.name).apply {
                id = parser.attr("id")
                href = parser.getAttributeValue("http://www.w3.org/1999/xlink", "href") ?: parser.attr("href")
                value =
                    listOf("content-type", "name", "value", "type").firstNotNullOfOrNull(parser::attr)
                number = parser.attr("number")
            }
        stack.last().children.add(node)
        stack.add(node)
    }

    private fun skipElement() =
        metadataOnly && parser.depth == 2 &&
            (parser.name == "body" || parser.name == "binary" && parser.attr("id") != book.coverId)

    private fun addText() {
        if (skipped == 0 && parser.depth > 0) {
            stack.last().children.add(requireNotNull(parser.text) { "Unsupported entity" })
        }
    }
}

private fun XmlPullParser.attr(name: String) = getAttributeValue(null, name)

internal class FictionBook(
    private val root: FbElement,
) {
    private val fiction get() = root.child("FictionBook")
    private val description get() = fiction?.child("description")
    private val info get() = description?.child("title-info")
    val coverId get() =
        info
            ?.child("coverpage")
            ?.child("image")
            ?.href
            ?.removePrefix("#")

    private fun binaries() = fiction?.elements().orEmpty().filter { it.name == "binary" }

    fun metadata(fileName: String): ExtractedMetadata {
        val fallback = FilenameMetadata.parse(fileName)
        val title = info
        val publication = description?.child("publish-info")
        val series = title?.child("sequence")
        val isbn = publication?.field("isbn")?.replace("-", "")?.replace(" ", "")
        val authors =
            title?.elements().orEmpty().filter { it.name == "author" }.mapNotNull { author ->
                listOfNotNull(author.field("first-name"), author.field("middle-name"), author.field("last-name"))
                    .joinToString(" ")
                    .ifEmpty { author.field("nickname") }
            }
        return fallback.copy(
            title = title?.field("book-title") ?: fallback.title,
            authors = authors.ifEmpty { fallback.authors },
            language = title?.field("lang"),
            description = title?.child("annotation")?.elements()?.joinToString("\n") { it.text().trim() },
            publisher = publication?.field("publisher"),
            publishedDate = publication?.field("year") ?: title?.child("date")?.value ?: title?.field("date"),
            seriesName = series?.value ?: fallback.seriesName,
            seriesIndex = series?.number?.toDoubleOrNull()?.takeIf(Double::isFinite) ?: fallback.seriesIndex,
            isbn10 = isbn?.takeIf { it.matches(Regex("[0-9]{9}[0-9Xx]")) },
            isbn13 = isbn?.takeIf { it.matches(Regex("[0-9]{13}")) },
            coverImage = binaries().firstOrNull { it.id != null && it.id == coverId }?.imageBytes(),
        )
    }

    fun publish(
        publication: Publication,
        fileName: String,
    ) {
        val images = mutableMapOf<String, String>()
        binaries().forEachIndexed { index, binary ->
            val extension =
                imageTypes[
                    binary.value
                        ?.substringBefore(';')
                        ?.trim()
                        ?.lowercase(),
                ] ?: return@forEachIndexed
            val path = "image-$index.$extension"
            val id = binary.id ?: return@forEachIndexed
            val bytes = binary.imageBytes() ?: return@forEachIndexed
            publication.image(path, "image/${if (extension == "jpg") "jpeg" else extension}", bytes, id == coverId)
            images[id] = path
        }
        val chapters =
            fiction
                ?.elements()
                .orEmpty()
                .filter { it.name == "body" }
                .flatMap(::splitBody)
        if (chapters.none { nodes -> nodes.any { it.isReadable(images) } }) {
            throw MetadataException("The FictionBook contains no readable content")
        }
        val renderer = FictionText(chapters, images)
        chapters.forEachIndexed { index, nodes ->
            val title =
                nodes
                    .firstNotNullOfOrNull {
                        if (it.name ==
                            "title"
                        ) {
                            it.headingText()
                        } else {
                            it.child("title")?.headingText()
                        }
                    }?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: (if (chapters.size == 1) info?.field("book-title") ?: fileName else "Section ${index + 1}")
            publication.chapter(title, renderer.chapter(nodes), renderer.sections(nodes))
        }
    }

    private fun FbElement.isReadable(images: Map<String, String>): Boolean =
        (name == "image" && href?.removePrefix("#") in images) ||
            children.any { if (it is FbElement) it.isReadable(images) else it.toString().isNotBlank() }

    private fun splitBody(body: FbElement): List<List<FbElement>> {
        val sections = mutableListOf<List<FbElement>>()
        var pending = mutableListOf<FbElement>()
        body.elements().forEach { element ->
            if (element.name == "section") {
                if (pending.isNotEmpty()) sections.add(pending)
                sections.add(listOf(element))
                pending = mutableListOf()
            } else {
                pending.add(element)
            }
        }
        if (pending.isNotEmpty()) sections.add(pending)
        return sections
    }

    private fun FbElement.imageBytes() = runCatching { Base64.getMimeDecoder().decode(text()) }.getOrNull()

    private companion object {
        val imageTypes = mapOf("image/jpeg" to "jpg", "image/jpg" to "jpg", "image/png" to "png", "image/gif" to "gif")
    }
}
