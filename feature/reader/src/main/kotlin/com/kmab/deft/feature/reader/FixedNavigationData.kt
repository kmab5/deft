package com.kmab.deft.feature.reader

import com.kmab.deft.format.fixed.OutlineEntry
import com.kmab.deft.format.fixed.PageSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Optional navigation metadata can be missing even when the page itself decodes successfully. */
internal fun PageSource.safeLabel(page: Int): String? = readOptional { label(page)?.takeIf(String::isNotBlank) }

internal fun PageSource.safeOutline(): List<OutlineEntry>? =
    readOptional { outline.filter { it.page in 0 until pageCount } }

// JNI, Android decoders and file adapters expose different exception types for a malformed optional field.
@Suppress("TooGenericExceptionCaught")
private inline fun <T> readOptional(read: () -> T): T? =
    try {
        read()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

internal data class FixedPageMatch(
    val page: Int,
    val name: String? = null,
) {
    fun caption(count: Int? = null): String {
        val prefix = name?.let { "$it · file page" } ?: "File page"
        return "$prefix ${page + 1}" + (count?.let { " of $it" } ?: "")
    }
}

private val querySpaces = Regex("\\s+")

internal suspend fun PageSource.findPages(query: String): List<FixedPageMatch> {
    val term = query.trim().replace(querySpaces, " ")
    val explicit = explicitFilePage.matchEntire(term)
    if (explicit != null) return listOfNotNull(physicalMatch(explicit.groupValues[1]))
    return if (term.isEmpty()) emptyList() else findDocumentDestinations(term)
}

private val explicitFilePage = Regex("""(?:file page |p\. ?)([0-9]+)""", RegexOption.IGNORE_CASE)

private fun PageSource.physicalMatch(number: String): FixedPageMatch? =
    number.toIntOrNull()?.takeIf { it in 1..pageCount }?.let { FixedPageMatch(it - 1) }

private suspend fun PageSource.findDocumentDestinations(term: String): List<FixedPageMatch> {
    val labelQuery = term.removePrefixIgnoringCase("page ")
    val matches = listOfNotNull(physicalMatch(term)).toMutableList()
    for (entry in safeOutline().orEmpty()) {
        currentCoroutineContext().ensureActive()
        if (entry.title
                .trim()
                .replace(querySpaces, " ")
                .contains(term, ignoreCase = true)
        ) {
            matches += FixedPageMatch(entry.page, entry.title)
        }
    }
    for (page in 0 until pageCount) {
        currentCoroutineContext().ensureActive()
        val label = safeLabel(page)?.trim() ?: continue
        if (label.equals(term, true) || label.equals(labelQuery, true)) matches += FixedPageMatch(page, "Page $label")
    }
    return matches.distinctBy { it.page }
}

private fun String.removePrefixIgnoringCase(prefix: String): String =
    if (startsWith(prefix, ignoreCase = true)) substring(prefix.length).trim() else this
