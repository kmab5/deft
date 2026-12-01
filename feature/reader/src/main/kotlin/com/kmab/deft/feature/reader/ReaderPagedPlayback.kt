package com.kmab.deft.feature.reader

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Wait for Readium to report the new physical page before starting its reading interval. */
internal class ReaderPagedPlayback(
    private val chapterPositions: Map<String, Int>,
) {
    private data class Page(
        val href: String,
        val index: Int,
        val count: Int,
    )

    private val current = MutableStateFlow<Page?>(null)

    fun changed(
        href: String,
        index: Int,
        total: Int,
    ) {
        current.value = Page(href, index, total)
    }

    suspend fun play(
        pace: AutoScrollPace,
        turn: () -> Boolean,
    ) {
        var page = awaitNextPage(null)
        while (page != null) {
            delay(pace.pageMillis(chapterPositions[page.href] ?: 0, page.count))
            if (!turn()) break
            page = awaitNextPage(page)
        }
    }

    private suspend fun awaitNextPage(previous: Page?): Page? =
        withTimeoutOrNull(PAGE_LOAD_TIMEOUT) { current.first { it != null && it != previous } }

    fun clear() {
        current.value = null
    }

    private companion object {
        const val PAGE_LOAD_TIMEOUT = 10_000L
    }
}
