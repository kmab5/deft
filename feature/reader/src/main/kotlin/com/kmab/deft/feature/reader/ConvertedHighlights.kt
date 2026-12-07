package com.kmab.deft.feature.reader

import com.kmab.deft.core.database.entity.HighlightEntity
import com.kmab.deft.format.readium.recoverPassages
import com.kmab.deft.library.notes.NotesRepository
import org.json.JSONObject

/** Recheck stale passages after a converter or per-book setting changes the EPUB's reading order. */
@Suppress("ReturnCount") // Native EPUBs and current revisions do not need a scan.
internal suspend fun NotesRepository.recoverConvertedHighlights(
    session: ReaderSession,
    values: List<HighlightEntity>,
): List<HighlightEntity> {
    val version = session.converterVersion ?: return values
    val stale =
        values.filter { saved ->
            JSONObject(saved.locator).optJSONObject("locations")?.optInt("deftConverterVersion", -1) != version
        }
    if (stale.isEmpty()) return values
    val anchors =
        stale.associateWith { saved ->
            parseLocator(saved.locator)?.let { old ->
                old.copy(
                    text =
                        old.text.copy(
                            highlight =
                                old.text.highlight ?: saved.text,
                        ),
                )
            }
        }
    val resolved = session.opened.publication.recoverPassages(anchors.values.filterNotNull())
    val replacements = mutableMapOf<Long, HighlightEntity>()
    for ((saved, anchor) in anchors) {
        val point = resolved[anchor]
        val json = point?.forVersion(version)?.toJSON() ?: JSONObject(saved.locator)
        val locations = json.optJSONObject("locations") ?: JSONObject().also { json.put("locations", it) }
        locations.put("deftConverterVersion", version)
        if (point == null) locations.put("deftPassageNeedsLocating", true)
        // Distinct notes may converge on one passage after reconversion; keep their individual identities.
        locations.put("deftAnnotationId", saved.id)
        val serialized = json.toString()
        val progress = point?.locations?.totalProgression ?: saved.totalProgression
        if (relocateHighlight(saved.bookId, saved.id, saved.locator, serialized, saved.text, progress)) {
            replacements[saved.id] = saved.copy(locator = serialized, totalProgression = progress)
        }
    }
    return values.map { replacements[it.id] ?: it }
}
