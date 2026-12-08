package com.kmab.deft.feature.reader

import android.content.Context
import android.net.Uri
import com.kmab.deft.core.database.model.BookDetails
import com.kmab.deft.core.model.LayoutKind
import com.kmab.deft.core.model.ReaderFont
import com.kmab.deft.core.model.ReaderPreferences
import com.kmab.deft.feature.readersettings.ReaderFontRepository
import com.kmab.deft.format.readium.OfflineEpubEngine
import com.kmab.deft.format.readium.OpenedEpub
import com.kmab.deft.format.readium.ReaderOpenException
import com.kmab.deft.format.readium.recoverPassages
import com.kmab.deft.library.scanner.BookRepository
import com.kmab.deft.library.scanner.ReaderBookPreparation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.locate
import org.readium.r2.shared.publication.services.locateProgression
import org.readium.r2.shared.publication.services.positions
import java.io.IOException

internal class ReaderSessionLoader(
    private val context: Context,
    private val books: BookRepository,
    private val fonts: ReaderFontRepository,
    private val preparation: ReaderBookPreparation,
    private val allowIgnored: Boolean = false,
) {
    suspend fun load(
        bookId: Long,
        restored: String?,
        defaults: ReaderPreferences,
        peek: Boolean = false,
        preparing: () -> Unit,
    ): ReaderSession {
        val details = books.getBook(bookId) ?: throw ReaderOpenException("This book is no longer in Deft.")
        unreadableReason(details)?.let { throw ReaderOpenException(it) }
        val catalog = fonts.awaitReady()
        var version: Int? = null
        val opened =
            if (details.book.format.needsConversion) {
                preparing()
                val lease = preparation.open(details)
                version = lease.version
                OfflineEpubEngine(context).openPrepared(lease.file, catalog, lease::close)
            } else {
                openPresentCopy(details, catalog)
            }
        var retained = false
        try {
            val publication = opened.publication
            val positions = withContext(Dispatchers.Default) { publication.positions() }
            val requested = parseLocator(restored) ?: parseLocator(details.book.currentLocator)
            val highlight = publication.openedHighlight(restored, requested, version)
            val progress = requested?.locations?.totalProgression ?: details.book.totalProgression
            val initial = publication.initialLocation(highlight.locator, version, progress)
            // A Notes launch keeps the saved place as its way back until the reader reads on from the note.
            val returnTo =
                parseLocator(details.book.currentLocator)
                    ?.takeIf { peek }
                    ?.let { publication.initialLocation(it, version, details.book.totalProgression) }
                    ?.takeUnless { it == initial }
            val session =
                ReaderSession(
                    bookId,
                    details.book.titleOverride ?: details.book.title,
                    opened,
                    catalog,
                    positions,
                    initial,
                    version,
                    highlight.unresolved,
                    openingScroll = books.openingScroll(bookId, defaults),
                    peekReturn = returnTo,
                )
            retained = true
            return session
        } finally {
            if (!retained) opened.close()
        }
    }

    private suspend fun openPresentCopy(
        details: BookDetails,
        catalog: List<ReaderFont>,
    ): OpenedEpub {
        var failure: Exception? = null
        for (file in details.files.filterNot { it.missing }) {
            try {
                return OfflineEpubEngine(context).open(Uri.parse(file.uri), details.book.contentHash, catalog)
            } catch (error: IOException) {
                failure = error
            } catch (error: SecurityException) {
                failure = error
            }
        }
        throw failure ?: ReaderOpenException("This book could not be opened.")
    }

    private fun unreadableReason(details: BookDetails): String? =
        when {
            details.book.ignored && !allowIgnored ->
                "This book is ignored. Restore it in Library settings before reading."
            details.book.drmProtected -> "Protected books cannot be opened in Deft."
            details.book.format.layout == LayoutKind.FIXED -> "Open this book with the fixed-layout reader."
            details.files.none { !it.missing } -> "This book is missing. Reconnect its library folder and scan again."
            else -> null
        }
}

private data class OpenedHighlight(
    val locator: Locator?,
    val unresolved: Long? = null,
)

/** A Notes launch may be the first open after reconversion. Recover its requested excerpt before navigation. */
private suspend fun Publication.openedHighlight(
    restored: String?,
    requested: Locator?,
    version: Int?,
): OpenedHighlight {
    val request = restored?.let { runCatching { JSONObject(it) }.getOrNull() }
    val id = request?.optLong("deftSourceHighlight")?.takeUnless { it == 0L }
    val previous = requested?.locations?.otherLocations?.get("deftConverterVersion") as? Number
    val stale = version != null && previous?.toInt() != version
    return if (id != null && requested != null && stale) {
        val recovered = recoverPassages(listOf(requested))[requested]
        OpenedHighlight(recovered?.forVersion(version), id.takeIf { recovered == null })
    } else {
        val unresolved = request?.optJSONObject("locations")?.optBoolean("deftPassageNeedsLocating") == true
        OpenedHighlight(requested.takeUnless { unresolved }, id.takeIf { unresolved })
    }
}

private suspend fun Publication.initialLocation(
    requested: Locator?,
    version: Int?,
    progress: Double,
): Locator? {
    val saved =
        requested?.takeIf { point ->
            point.matchesVersion(version) &&
                readingOrder.any {
                    it.href.toString().substringBefore('#') == point.href.toString().substringBefore('#')
                }
        }
    return saved?.let { point ->
        locate(point)?.let { resolved ->
            point.copy(
                locations =
                    point.locations.copy(
                        totalProgression = point.locations.totalProgression ?: resolved.locations.totalProgression,
                        position = point.locations.position ?: resolved.locations.position,
                    ),
            )
        }
    } ?: locateProgression(progress.coerceIn(0.0, 1.0))
}
