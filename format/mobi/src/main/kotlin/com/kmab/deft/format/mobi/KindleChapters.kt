package com.kmab.deft.format.mobi

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import org.jsoup.parser.Tag
import org.jsoup.parser.TagSet
import java.io.File

/** Resolve links after all Kindle flows have been divided into EPUB spine items. */
internal class KindleChapters(
    private val staging: File,
    private val title: String,
) {
    private val anchors = mutableMapOf<String, String>()
    private val repaired = mutableMapOf<Pair<String, String>, String>()
    private val sources = linkedMapOf<String, String>()

    fun prepare(
        name: String,
        list: Element,
        inferMissing: Boolean,
    ): List<String> {
        val parser = Parser.htmlParser().tagSet(TagSet.Html().add(Tag("mbp:pagebreak").set(Tag.Void)))
        val doc = Jsoup.parse(staging.resolve(name).readText(), "", parser)
        val root = doc.selectFirst("html")!!
        root.attr("xmlns", "http://www.w3.org/1999/xhtml").attr("xmlns:epub", "http://www.idpf.org/2007/ops")
        if (doc.title().isBlank()) doc.title(title)
        doc.select("a[name]:not([id])").forEach { it.attr("id", it.attr("name")) }
        val contents = doc.selectFirst("guide reference[type=toc]")?.attr("href").orEmpty()
        doc.select("guide").remove()
        normalizeLegacyLayout(doc)
        val links = list.select("a").filter { it.attr("href").substringBefore('#') == name }
        repairRepeatedDestinations(name, doc, links)
        val directions = if (inferMissing && links.size <= 1) inferContents(name, doc, list, links, contents) else links
        val boundaries =
            directions
                .mapNotNull { a ->
                    a
                        .attr(
                            "href",
                        ).substringAfter('#', "")
                        .takeIf(String::isNotEmpty)
                        ?.let(doc::getElementById)
                        ?.let(::blockStart)
                }.toSet()
        val sections = if (boundaries.isEmpty()) listOf(doc) else divideAt(doc, boundaries)
        return sections.mapIndexed { index, section ->
            if (sections.size > 1) trimChapterEdges(section)
            val path = if (index == 0) name else "${name.substringBeforeLast('.')}-${index + 1}.xhtml"
            for (anchor in section.select("[id]")) anchors.putIfAbsent("$name#${anchor.id()}", "$path#${anchor.id()}")
            section
                .outputSettings()
                .syntax(Document.OutputSettings.Syntax.xml)
                .prettyPrint(false)
                .escapeMode(org.jsoup.nodes.Entities.EscapeMode.xhtml)
            section.childNodes().filterIsInstance<org.jsoup.nodes.DocumentType>().forEach { it.remove() }
            staging.resolve(path).writeText(section.outerHtml())
            sources[path] = name
            path
        }
    }

    private fun repairRepeatedDestinations(
        name: String,
        doc: Document,
        links: List<Element>,
    ) {
        val repeated = links.groupingBy { it.attr("href") }.eachCount().filterValues { it > 1 }
        if (repeated.isEmpty()) return
        val named = doc.select("[id]").filter { it.hasText() }.groupBy { it.text() }
        val ambiguous = links.filter { it.attr("href") in repeated }.groupBy { it.attr("href") to it.text() }
        for ((key, entries) in ambiguous) {
            val candidates = named[key.second].orEmpty()
            if (candidates.size != entries.size) continue
            entries.zip(candidates).forEach { (entry, anchor) ->
                val target = "$name#${anchor.id()}"
                if (entries.size == 1) repaired[key] = target
                entry.attr("href", target)
            }
        }
    }

    private fun inferContents(
        name: String,
        doc: Document,
        list: Element,
        links: List<Element>,
        contents: String,
    ): List<Element> {
        val linked = linkedContents(doc, name, contents)
        if (linked.size > 1) {
            val outline = links.singleOrNull()?.parent()?.appendElement("ol") ?: list
            return linked.map { anchor ->
                outline
                    .appendElement("li")
                    .appendElement("a")
                    .attr(
                        "href",
                        name + "#" + anchor.attr("href").substringAfter('#'),
                    ).text(anchor.text())
            }
        }
        return outlineFromHeadings(name, doc, list, links)
    }

    private fun outlineFromHeadings(
        name: String,
        doc: Document,
        list: Element,
        links: List<Element>,
    ): List<Element> {
        val afterBreak = pageTitles(doc)
        val headings =
            doc.select("h1,h2,h3,p").filter {
                it.hasText() && it.select("a[href]").isEmpty() &&
                    (it.normalName() != "p" || it in afterBreak || CHAPTER.matches(it.text()))
            }
        if (headings.size < 2) {
            return links.ifEmpty {
                val label = headings.firstOrNull()?.text() ?: doc.title()
                listOf(
                    list
                        .appendElement("li")
                        .appendElement("a")
                        .attr("href", name)
                        .text(label),
                )
            }
        }
        val parent = links.singleOrNull()?.parent()
        val outline = parent?.appendElement("ol") ?: list
        return headings.mapIndexed { index, heading ->
            if (heading.id().isEmpty()) {
                var id = "deft-heading-$index"
                while (doc.getElementById(id) != null) id += "-"
                heading.attr("id", id)
            }
            outline
                .appendElement("li")
                .appendElement("a")
                .attr("href", "$name#${heading.id()}")
                .text(heading.text())
        }
    }

    fun destination(
        source: String,
        href: String,
        label: String = "",
    ): String {
        val full = if (href.startsWith('#')) source + href else href
        return anchors[repaired[full to label] ?: full] ?: href
    }

    fun write(emit: (String, Document) -> Unit) {
        for ((path, source) in sources) {
            val doc = Jsoup.parse(staging.resolve(path).readText(), "", Parser.xmlParser())
            for (link in doc.select("[href]")) link.attr("href", destination(source, link.attr("href"), link.text()))
            emit(path, doc)
        }
    }
}

/** A guide points at the start of the publisher's contents, bounded by a page break or its first target. */
private fun linkedContents(
    doc: Document,
    name: String,
    href: String,
): List<Element> {
    val id = href.substringAfter('#', "").takeIf(String::isNotBlank)
    val start = id?.let(doc::getElementById) ?: return emptyList()
    val links = linkedMapOf<String, Element>()
    for (node in doc
        .body()
        .getAllElements()
        .dropWhile { it != start }
        .drop(1)) {
        if (node.hasClass("deft-pagebreak") || node.id() in links) break
        val path = node.attr("href")
        val target = path.substringAfter('#', "")
        val localTarget = target.isNotEmpty() && path.substringBefore('#') in setOf("", name)
        val namedLink = node.normalName() == "a" && node.hasText()
        if (localTarget && namedLink && doc.getElementById(target) != null) {
            links.putIfAbsent(target, node)
        }
    }
    return links.values.toList()
}

private fun pageTitles(doc: Document): Set<Element> {
    val titles = mutableSetOf<Element>()
    for (marker in doc.select(".deft-pagebreak")) {
        val next = marker.nextElementSiblings().firstOrNull { it.hasText() }
        val heading = next?.takeIf { it.normalName() == "p" } ?: next?.selectFirst("p") ?: continue
        if (heading.text().length <= MAX_HEADING_LENGTH &&
            (heading.attr("align").equals("center", true) || heading.selectFirst("b,strong") != null)
        ) {
            titles.add(heading)
        }
    }
    return titles
}

private const val MAX_HEADING_LENGTH = 120

private fun trimChapterEdges(doc: Document) {
    // Kindle authors often pad a simulated page with many BRs before its first heading.
    val leaves = doc.body().getAllElements().filter { it.childrenSize() == 0 || it.ownText().isNotBlank() }

    fun removeBreak(element: Element) {
        if (element.id().isEmpty()) element.remove() else element.replaceWith(Element("span").attr("id", element.id()))
    }

    fun visible(it: Element) = it.hasText() || it.`is`("img,svg,video")
    leaves
        .takeWhile {
            !visible(it)
        }.filter { it.normalName() == "br" || it.hasClass("deft-pagebreak") }
        .forEach(::removeBreak)
    leaves
        .asReversed()
        .takeWhile { !visible(it) }
        .filter { it.hasClass("deft-pagebreak") }
        .forEach(::removeBreak)
}

private val CHAPTER = Regex("""(?i)(?:chapter|part|book)\s+(?:\d+|[ivxlcdm]+|[\p{L}-]+)(?:\s*[:.\-–—].{0,90})?""")
private val LENGTH = Regex("""-?\d+(?:\.\d+)?(?:pt|px|em|%)?""")

private fun normalizeLegacyLayout(doc: Document) {
    doc.select("mbp|pagebreak").forEach {
        it.tagName("hr").addClass("deft-pagebreak")
    }
    for (p in doc.select("p[height], p[width]")) {
        fun dimension(property: String): String? =
            p.attr(property).takeIf(LENGTH::matches)?.let {
                if (it.last().isDigit()) "${it}pt" else it
            }
        val before = dimension("height")?.let { "margin-top:$it;margin-bottom:0;" }.orEmpty()
        val indent = dimension("width")?.let { "text-indent:$it;" }.orEmpty()
        p.attr("style", before + indent + p.attr("style"))
    }
    doc.head().appendElement("style").appendText(
        "pre{white-space:pre-wrap;overflow-wrap:anywhere;text-align:start}" +
            ".deft-pagebreak{border:0;height:0;margin:0;break-before:page;page-break-before:always}",
    )
}

/** Include a heading's enclosing paragraph when its target is a named inline anchor. */
private fun blockStart(target: Element): Element =
    target.closest("p,h1,h2,h3,h4,h5,h6")?.takeIf { it.text().startsWith(target.text()) && target.hasText() } ?: target

private fun divideAt(
    doc: Document,
    boundaries: Set<Element>,
): List<Document> {
    val ancestors = boundaries.flatMap { it.parents() }.toSet()
    val children = doc.body().childNodes().toList()
    children.forEach { it.remove() }
    val sections = mutableListOf(doc.clone())
    var hasContent = false
    val copied = mutableSetOf<Element>()
    val wrappers = mutableMapOf<Element, Element>()

    fun container(original: Element): Element {
        if (original == doc.body()) return sections.last().body()
        return wrappers.getOrPut(original) {
            val copy = original.shallowClone()
            if (!copied.add(original)) copy.removeAttr("id")
            container(original.parent() ?: doc.body()).appendChild(copy)
            copy
        }
    }

    fun visit(
        node: Node,
        parent: Element,
    ) {
        if (node in boundaries && hasContent) {
            sections += doc.clone()
            wrappers.clear()
            hasContent = false
        }
        if (node is Element && node in ancestors) {
            node.childNodes().toList().forEach { visit(it, node) }
        } else {
            container(parent).appendChild(node)
            hasContent = hasContent || node.hasReadingContent()
        }
    }
    children.forEach { visit(it, doc.body()) }
    return sections
}

private fun Node.hasReadingContent(): Boolean =
    when (this) {
        is TextNode -> !isBlank
        is Element -> hasText() || `is`("img,svg,video") || selectFirst("img,svg,video") != null
        else -> false
    }
