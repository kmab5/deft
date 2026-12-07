package com.kmab.deft.format.readium

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.positions
import org.readium.r2.shared.util.use
import kotlin.coroutines.coroutineContext

/** Verify the saved DOM range, then look for a unique quote and context across the reading order. */
suspend fun Publication.recoverPassages(saved: List<Locator>): Map<Locator, Locator?> =
    withContext(Dispatchers.Default) {
        val matches = saved.associateWith { PassageMatch() }
        val positions = positions()
        var complete = true
        for ((index, link) in readingOrder.withIndex()) {
            coroutineContext.ensureActive()
            val bytes = get(link)?.use { it.read(0L..MAX_CHAPTER_BYTES).getOrNull() }
            val base = locatorFromLink(link)
            if (bytes == null || bytes.size > MAX_CHAPTER_BYTES || base == null) {
                complete = false
                continue
            }
            val chapter = ChapterPassages(Jsoup.parse(bytes.inputStream(), null, ""))
            for ((old, match) in matches) {
                coroutineContext.ensureActive()
                chapter.find(old, base.href.removeFragment() == old.href.removeFragment()) { hit ->
                    match.offer(hit.score) {
                        val anchor = searchLocation(base, positions, hit.start.toDouble() / chapter.length, index)
                        chapter.locator(anchor, hit)
                    }
                }
            }
        }
        matches.mapValues { (_, match) -> match.result(complete) }
    }

private const val MAX_CHAPTER_BYTES = 8_000_000L
private const val CONTEXT_LENGTH = 128
private const val MIN_PARTIAL_CONTEXT = 12
private const val VERIFIED_RANGE = Int.MAX_VALUE

private class PassageMatch {
    private var bestScore = -1
    private var anchor: Locator? = null

    fun offer(
        score: Int,
        locator: () -> Locator,
    ) {
        if (score == bestScore) anchor = null
        if (score > bestScore) {
            bestScore = score
            anchor = locator()
        }
    }

    fun result(complete: Boolean) = anchor.takeIf { complete || bestScore == VERIFIED_RANGE }
}

private data class TextHit(
    val start: Int,
    val end: Int,
    val score: Int,
)

/** Browser Range.toString() concatenates descendant text nodes without inserting block separators. */
private class ChapterPassages(
    private val document: Document,
) {
    private val nodes =
        document
            .body()
            .nodeStream()
            .filter { it is TextNode }
            .iterator()
            .asSequence()
            .filterIsInstance<TextNode>()
            .filter { it.wholeText.isNotEmpty() }
            .toList()
    private val offsets = IntArray(nodes.size)
    private val raw =
        buildString {
            nodes.forEachIndexed { index, node ->
                offsets[index] = length
                append(node.wholeText)
            }
        }
    private val normalized by lazy { NormalizedPassageText(raw) }
    val length get() = raw.length.coerceAtLeast(1)

    fun find(
        old: Locator,
        sameChapter: Boolean,
        offer: (TextHit) -> Unit,
    ) {
        val range = old.toJSON().optJSONObject("locations")?.optJSONObject("domRange")
        val quote = range?.optString("text")?.takeIf(String::isNotBlank) ?: old.text.highlight.orEmpty()
        if (quote.isBlank()) return
        val exact = if (sameChapter && range != null) verifiedRange(range, quote) else null
        if (exact != null) {
            offer(exact)
        } else {
            normalized.occurrences(quote) { start, end ->
                val left = raw.substring((start - CONTEXT_LENGTH).coerceAtLeast(0), start)
                val right = raw.substring(end, (end + CONTEXT_LENGTH).coerceAtMost(raw.length))
                val prefix = old.text.before.orEmpty()
                val suffix = old.text.after.orEmpty()
                val score =
                    contextScore(left.commonSuffixWith(prefix), prefix) +
                        contextScore(right.commonPrefixWith(suffix), suffix)
                offer(TextHit(start, end, score))
            }
        }
    }

    // Shared punctuation and whitespace alone cannot disambiguate repeated quotes.
    private fun contextScore(
        shared: String,
        wanted: String,
    ): Int =
        shared.length.takeIf { shared.isNotBlank() && (shared == wanted || shared.length >= MIN_PARTIAL_CONTEXT) } ?: 0

    private fun verifiedRange(
        range: JSONObject,
        quote: String,
    ): TextHit? {
        val start = offset(range.optJSONObject("start")) ?: return null
        val end = offset(range.optJSONObject("end"))
        return if (end != null && end - start == quote.length && raw.startsWith(quote, start)) {
            TextHit(start, end, VERIFIED_RANGE)
        } else {
            null
        }
    }

    @Suppress("ReturnCount") // Unsupported DOM endpoints fall back to matching quoted text.
    private fun offset(point: JSONObject?): Int? {
        val selector = point?.optString("cssSelector")?.takeIf(String::isNotBlank) ?: return null
        // Jsoup excludes the document root from :nth-child queries. In browser-generated paths
        // the first index always identifies document.documentElement.
        val path = selector.replaceFirst(Regex("^\\*:nth-child\\(1\\)"), "html")
        val element = runCatching { document.selectFirst(path) }.getOrNull() ?: return null
        if (point.has("childOffset")) return elementOffset(element, point.optInt("childOffset", -1))
        val node = element.textNodes().getOrNull(point.optInt("textNodeIndex"))
        val index = nodes.indexOf(node)
        val offset = point.optInt("charOffset", -1)
        return if (index >= 0 && offset in 0..nodes[index].wholeText.length) offsets[index] + offset else null
    }

    private fun elementOffset(
        element: Element,
        childOffset: Int,
    ): Int? {
        if (childOffset !in 0..element.childNodeSize()) return null
        val first =
            element
                .nodeStream()
                .filter { it is TextNode && it.wholeText.isNotEmpty() }
                .findFirst()
                .orElse(null)
        val index = nodes.indexOf(first)
        val preceding =
            element.childNodes().take(childOffset).sumOf { child ->
                child
                    .nodeStream()
                    .filter { it is TextNode }
                    .mapToInt { (it as TextNode).wholeText.length }
                    .sum()
            }
        return offsets.getOrNull(index)?.plus(preceding)
    }

    fun locator(
        base: Locator,
        hit: TextHit,
    ): Locator {
        val json = base.toJSON()
        val locations = json.optJSONObject("locations") ?: JSONObject().also { json.put("locations", it) }
        val quote = raw.substring(hit.start, hit.end)
        val range =
            JSONObject()
                .put(
                    "start",
                    point(hit.start, false),
                ).put("end", point(hit.end, true))
                .put("text", quote)
        locations.put("domRange", range)
        json.put(
            "text",
            JSONObject()
                .put("highlight", quote)
                .put("before", raw.substring((hit.start - CONTEXT_LENGTH).coerceAtLeast(0), hit.start))
                .put("after", raw.substring(hit.end, (hit.end + CONTEXT_LENGTH).coerceAtMost(raw.length))),
        )
        return requireNotNull(Locator.fromJSON(json))
    }

    private fun point(
        position: Int,
        end: Boolean,
    ): JSONObject {
        val needle = if (end) position - 1 else position
        val search = offsets.binarySearch(needle)
        val index = if (search >= 0) search else -search - 2
        val node = nodes[index]
        val element = node.parent() as Element
        val selector =
            generateSequence(element) { it.parent()?.takeUnless { p -> p is Document } }
                .map { "*:nth-child(${it.elementSiblingIndex() + 1})" }
                .toList()
                .asReversed()
                .joinToString(" > ")
        return JSONObject()
            .put("cssSelector", selector)
            .put("textNodeIndex", element.textNodes().indexOf(node))
            .put("charOffset", position - offsets[index])
    }
}

/** Normalize whitespace for quotation matching while retaining exact offsets in the rendered text. */
private class NormalizedPassageText(
    raw: String,
) {
    private val original = IntArray(raw.length + 1)
    private val normalized =
        buildString {
            raw.forEachIndexed { index, char ->
                if (!char.isWhitespace() || lastOrNull() != ' ') {
                    original[length] = index
                    append(if (char.isWhitespace()) ' ' else char)
                }
            }
            original[length] = raw.length
        }

    fun occurrences(
        quote: String,
        visit: (Int, Int) -> Unit,
    ) {
        val needle = quote.trim().replace(WHITESPACE, " ")
        var start = normalized.indexOf(needle)
        while (needle.isNotEmpty() && start >= 0) {
            visit(original[start], original[start + needle.length])
            start = normalized.indexOf(needle, start + 1)
        }
    }

    companion object {
        private val WHITESPACE = Regex("\\s+")
    }
}
