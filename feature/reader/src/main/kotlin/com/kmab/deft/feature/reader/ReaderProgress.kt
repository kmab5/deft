package com.kmab.deft.feature.reader

import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.util.Url
import kotlin.math.roundToLong

/** Reflowable page labels use stable EPUB positions so changing typography does not renumber them. */
internal fun progressTarget(
    positions: List<Locator>,
    progress: Float,
): Locator? =
    positions.lastOrNull { (it.locations.totalProgression ?: 0.0) <= progress.toDouble() }
        ?: positions.firstOrNull()

internal fun progressLabel(
    progress: Float,
    positions: List<Locator>,
    showLocations: Boolean,
): String {
    if (showLocations && positions.isNotEmpty()) {
        val location = progressTarget(positions, progress)?.locations?.position ?: 1
        return "page $location / ${positions.size}"
    }
    return "${(progress.coerceIn(0f, 1f) * PERCENT).toInt()}%"
}

internal fun remainingTimeLabel(
    progress: Float,
    totalPositions: Int,
    pagesPerHour: Double?,
): String? {
    val rate = pagesPerHour?.takeIf { it.isFinite() && it > 0 }
    if (rate == null || totalPositions <= 0 || !progress.isFinite()) return null
    val remaining = totalPositions * (1.0 - progress.coerceIn(0f, 1f))
    val minutes = (remaining * MINUTES_PER_HOUR / rate).roundToLong()
    val hours = minutes / MINUTES_PER_HOUR
    val remainder = minutes % MINUTES_PER_HOUR
    return when {
        remaining > 0 && minutes == 0L -> "<1m left"
        hours == 0L -> "${minutes}m left"
        remainder == 0L -> "${hours}h left"
        else -> "${hours}h ${remainder}m left"
    }
}

internal fun ReaderSession.progressPositions(): List<Locator> =
    positions.map { locator -> locator.copy(title = chapters.title(locator)) }

internal class ChapterLabels(
    contents: List<Link>,
    readingOrder: List<Link>,
) {
    private val exact = mutableMapOf<Url, String>()
    private val byResource = mutableMapOf<Url, String>()

    private val starts = mutableSetOf<Url>()

    init {
        for (link in contents.flattenLinks()) {
            val title = link.title?.takeIf(String::isNotBlank) ?: continue
            val url = link.url()
            starts += url.removeFragment()
            exact.putIfAbsent(url, title)
            byResource.putIfAbsent(url.removeFragment(), title)
        }
        var chapter: String? = null
        readingOrder.forEachIndexed { index, link ->
            val url = link.url().removeFragment()
            chapter = byResource[url] ?: link.title?.takeIf(String::isNotBlank) ?: chapter
            byResource.putIfAbsent(url, chapter ?: "chapter ${index + 1}")
        }
    }

    fun startsChapter(href: Url): Boolean = starts.isEmpty() || href.removeFragment() in starts

    fun title(locator: Locator?): String =
        locator?.title?.takeIf(String::isNotBlank) ?: exact[locator?.href]
            ?: byResource[locator?.href?.removeFragment()] ?: "reading progress"
}

private fun List<org.readium.r2.shared.publication.Link>.flattenLinks(
    depth: Int = 0,
): List<org.readium.r2.shared.publication.Link> =
    flatMap { listOf(it) + if (depth < MAX_DEPTH) it.children.flattenLinks(depth + 1) else emptyList() }

private const val PERCENT = 100
private const val MAX_DEPTH = 12

private const val MINUTES_PER_HOUR = 60L
