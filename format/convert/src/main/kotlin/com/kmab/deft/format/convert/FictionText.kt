package com.kmab.deft.format.convert

import java.net.URI
import java.net.URISyntaxException

internal class FictionText(
    chapters: List<List<FbElement>>,
    private val images: Map<String, String>,
) {
    private val targets = mutableMapOf<String, String>()
    private val anchors = mutableMapOf<FbElement, String>()

    init {
        chapters.forEachIndexed { index, elements ->
            elements.forEach { collect(it, chapterPath(index)) }
        }
    }

    private fun collect(
        element: FbElement,
        page: String,
    ) {
        if (element.id != null || element.name == "section") {
            val anchor = "ref-${anchors.size}"
            anchors[element] = anchor
            element.id?.let { targets.putIfAbsent(it, "$page#$anchor") }
        }
        element.elements().forEach { collect(it, page) }
    }

    fun chapter(elements: List<FbElement>) = buildString { elements.forEach { render(it, 0) } }

    fun sections(nodes: List<FbElement>): List<ContentsSection> = nodes.flatMap { nestedSections(it) }

    private fun nestedSections(parent: FbElement): List<ContentsSection> =
        parent.elements().filter { it.name == "section" }.flatMap { section ->
            val children = nestedSections(section)
            val label = section.child("title")?.headingText()
            if (label.isNullOrBlank()) children else listOf(ContentsSection(anchors.getValue(section), label, children))
        }

    private fun StringBuilder.render(
        element: FbElement,
        depth: Int,
    ) {
        val id = anchors[element]?.let { """ id="$it"""" }.orEmpty()
        val href = element.href?.takeIf { it.startsWith("#") }?.drop(1)
        when (element.name) {
            "image" -> images[href]?.let { append("""<img$id src="$it" alt=""/>""") }
            "empty-line" -> append("<br$id/>")
            "title", "subtitle" -> heading(element, depth, id)
            else -> {
                val tag = tags[element.name] ?: "span"
                val link = if (element.name == "a") linkAttribute(element.href) else ""
                append("<$tag$id$link>")
                children(element, if (element.name == "section") depth + 1 else depth)
                append("</$tag>")
            }
        }
    }

    private fun linkAttribute(href: String?): String {
        val target =
            when {
                href == null -> null
                href.startsWith("#") -> targets[href.drop(1)]
                else -> externalCitation(href)
            }
        return target?.let { """ href="${it.xml()}"""" }.orEmpty()
    }

    private fun externalCitation(href: String): String? =
        try {
            val url = URI(href)
            href.takeIf { url.scheme?.lowercase() in setOf("http", "https") && !url.rawAuthority.isNullOrEmpty() }
        } catch (_: URISyntaxException) {
            null
        }

    private fun StringBuilder.heading(
        element: FbElement,
        depth: Int,
        id: String,
    ) {
        val heading = "h${depth.coerceIn(1, MAX_HEADING_LEVEL)}"
        append("<$heading$id>")
        val lines = element.elements().filter { it.name == "p" }
        if (lines.isEmpty()) children(element, depth)
        lines.forEachIndexed { index, line ->
            if (index > 0) append("<br/>")
            val anchor = anchors[line]
            if (anchor != null) append("""<span id="$anchor">""")
            children(line, depth)
            if (anchor != null) append("</span>")
        }
        append("</$heading>")
    }

    private fun StringBuilder.children(
        element: FbElement,
        depth: Int,
    ) {
        element.children.forEach {
            if (it is FbElement) render(it, depth) else append(it.toString().xml())
        }
    }

    private companion object {
        const val MAX_HEADING_LEVEL = 6
        val tags =
            mapOf(
                "section" to "section",
                "p" to "p",
                "emphasis" to "em",
                "strong" to "strong",
                "a" to "a",
                "strikethrough" to "s",
                "sub" to "sub",
                "sup" to "sup",
                "code" to "code",
                "cite" to "blockquote",
                "epigraph" to "blockquote",
                "poem" to "div",
                "stanza" to "div",
                "v" to "div",
                "text-author" to "p",
                "table" to "table",
                "tr" to "tr",
                "td" to "td",
                "th" to "th",
                "date" to "p",
            )
    }
}
