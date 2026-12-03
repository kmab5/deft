package com.kmab.deft.feature.reader

import com.kmab.deft.format.fixed.OutlineEntry
import com.kmab.deft.format.fixed.PageSource
import kotlinx.coroutines.CancellationException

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
