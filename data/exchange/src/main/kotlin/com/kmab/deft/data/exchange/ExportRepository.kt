package com.kmab.deft.data.exchange

import android.database.Cursor
import androidx.room.withTransaction
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.ReadingSessionEntity
import com.kmab.deft.core.database.fixedPreferences
import com.kmab.deft.core.datastore.TrackingSettingsRepository
import com.kmab.deft.core.model.ReadThrough
import com.kmab.deft.core.model.ReadingSession
import com.kmab.deft.core.model.TrackingPreferences
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import javax.inject.Inject

class ExportRepository internal constructor(
    private val database: AppDatabase,
    private val preferencesProvider: suspend () -> TrackingPreferences,
) {
    @Inject
    constructor(database: AppDatabase, settings: TrackingSettingsRepository) :
        this(database, { settings.preferences.first() })

    suspend fun snapshot(selected: Set<Long>?): ExportSnapshot {
        val preferences = preferencesProvider()
        return database.withTransaction {
            val organization = database.organizationDao()
            val eligible = organization.visibleBookIds().toSet()
            val scope = selected?.intersect(eligible) ?: eligible
            val authors = organization.authors().associateBy { it.id }
            val credits = organization.effectiveAuthorLinks().filter { it.bookId in scope }.groupBy { it.bookId }
            val identifiers = database.metadataDao().allIdentifiers().groupBy { it.bookId }
            val contributors = database.metadataDao().allContributors().groupBy { it.bookId }
            val names = organization.catalogNames().groupBy { it.authorId }
            val marks = annotations(scope)
            val tracking = database.trackingDao()
            val reads = readThroughs(scope)
            val books =
                books(scope).map { book ->
                    val people = credits[book.id].orEmpty().mapNotNull { authors[it.authorId] }
                    val credited =
                        credits[book.id].orEmpty().mapNotNull { link ->
                            val author = authors[link.authorId] ?: return@mapNotNull null
                            val name = link.creditName ?: author.name
                            val root = authors[author.identityId] ?: author
                            ProfileCredit(
                                name,
                                "author",
                                root.name.takeUnless { it == name },
                                names[root.id].orEmpty().associate { it.catalog to it.name },
                            )
                        }
                    val roles = contributors[book.id].orEmpty().map { ProfileCredit(it.name, it.role) }
                    book.copy(
                        identifiers = identifiers[book.id].orEmpty().map { it.portableIdentifier() },
                        credits = credited + roles,
                        authors = credited.map { it.name },
                        firstAuthorSortName = people.firstOrNull()?.sortName,
                        reads = reads[book.id].orEmpty(),
                        marks = marks[book.id].orEmpty(),
                    )
                }
            ExportSnapshot(
                books,
                categories(eligible),
                tracking.statsSessions().filter { it.bookId in scope }.map { it.session() },
                streakMinutes = preferences.streakMinutes,
                resets = preferences.statsResetAt,
            )
        }
    }

    private suspend fun readThroughs(scope: Set<Long>) =
        database.trackingDao().statsReadThroughs().filter { it.bookId in scope }.groupBy({ it.bookId }, {
            ReadThrough(
                it.id,
                it.bookId,
                it.startedAt,
                it.endedAt,
                it.outcome,
                it.finishPromptShown,
                it.endZoneOffsetSeconds,
                rating = it.rating,
            )
        })

    private fun books(scope: Set<Long>): List<ExportBook> =
        buildList {
            val sql =
                """
                SELECT b.id, b.contentHash, COALESCE(b.titleOverride,b.title), b.format, b.addedAt,
                       b.rating, b.favorite, b.review, b.publisher, b.publishedDate, b.pageCount,
                       m.editionId, m.workId, m.isbn10, m.isbn13, m.canonicalTitle, m.canonicalAuthors,
                       b.isbn10, b.isbn13, b.readerPrefsJson, b.ratingOverride, b.hideExtractedAuthors
                FROM books b LEFT JOIN edition_matches m ON b.id = m.bookId
                WHERE b.ignored = 0 ORDER BY b.contentHash
                """.trimIndent()
            database.openHelper.readableDatabase.query(sql).use { row ->
                while (row.moveToNext()) {
                    val id = row.getLong(0)
                    if (id in scope) add(row.exportBook(id))
                }
            }
        }

    @Suppress("MagicNumber")
    private fun Cursor.exportBook(id: Long) =
        ExportBook(
            id = id,
            hash = getString(1),
            title = getString(2),
            authors = emptyList(),
            format = getString(3),
            addedAt = Instant.ofEpochMilli(getLong(4)),
            rating = if (isNull(5)) null else getDouble(5),
            favorite = getInt(6) != 0,
            review = getString(7),
            publisher = getString(8),
            year = getString(9),
            pages = if (isNull(10)) null else getInt(10),
            edition =
                getString(11)?.let {
                    val authors = JSONArray(getString(16))
                    ExportEdition(
                        it,
                        getString(12)?.takeIf(String::isNotBlank),
                        getString(13),
                        getString(14),
                        getString(15),
                        List(authors.length()) { index -> authors.getString(index) },
                    )
                },
            authorCreditsHidden = getInt(21) != 0,
            localIsbn10 = getString(17),
            localIsbn13 = getString(18),
            fixedPreferences = fixedPreferences(getString(19)),
            ratingOverride = if (isNull(20)) null else getDouble(20),
        )

    private suspend fun categories(eligible: Set<Long>): List<ExportCategory> {
        val dao = database.organizationDao()
        val names = dao.types().associate { it.id to it.name }
        val types = dao.typeLinks().groupBy { it.categoryId }
        val members = dao.members().filter { it.bookId in eligible }.groupBy { it.categoryId }
        return dao.categories().map { category ->
            ExportCategory(
                category.name,
                types[category.id].orEmpty().mapNotNull { names[it.typeId] }.sorted(),
                members[category.id].orEmpty().sortedWith(compareBy({ it.position }, { it.bookId })).associate {
                    it.bookId to
                        it.position
                },
                category.ratingOverride,
            )
        }
    }

    @Suppress("MagicNumber")
    private fun annotations(scope: Set<Long>): Map<Long, List<ExportMark>> {
        val result = mutableMapOf<Long, MutableList<ExportMark>>()
        database.openHelper.readableDatabase
            .query(
                """
                SELECT h.bookId, h.note, h.text, h.locator, b.format, h.color, b.contentHash, h.id, h.createdAt,
                       h.totalProgression, h.underline
                FROM highlights h JOIN books b ON b.id = h.bookId
                ORDER BY h.bookId, h.totalProgression, h.id
                """.trimIndent(),
            ).use { row ->
                while (row.moveToNext()) {
                    val id = row.getLong(0)
                    if (id !in scope) continue
                    val locator =
                        try {
                            JSONObject(row.getString(3))
                        } catch (_: JSONException) {
                            null
                        }
                    val chapter = locator?.optString("title")?.takeIf { it.isNotBlank() && it != "null" }
                    val locations = locator?.optJSONObject("locations")
                    val page = locations?.annotationPage(row.getString(4))
                    val fixedNote = locator?.has("noteId") == true && page != null
                    result.getOrPut(id) { mutableListOf() }.add(
                        ExportMark(
                            row.getString(1)?.takeIf(String::isNotBlank),
                            row.getString(2)?.takeIf { !fixedNote && it.isNotBlank() },
                            chapter,
                            page,
                            locations?.pagePoint()?.takeIf { fixedNote },
                            row.getString(5).takeUnless { it == "NONE" },
                            locator?.let { row.anchor(it) },
                        ),
                    )
                }
            }
        return result
    }
}

@Suppress("MagicNumber")
private fun Cursor.anchor(locator: JSONObject): String? {
    val safe = AnnotationAnchors.coordinates(locator) ?: return null
    val hash = getString(6)
    return JSONObject()
        .put("bookHash", hash)
        .put("id", AnnotationAnchors.key(hash, getLong(7), Instant.ofEpochMilli(getLong(8))))
        .put("locator", safe)
        .put("progression", getDouble(9))
        .put("color", getString(5))
        .put("underline", getInt(10) != 0)
        .toString()
}

private fun JSONObject.pagePoint(): Pair<Double, Double>? {
    val x = optDouble("x")
    val y = optDouble("y")
    return if (x in 0.0..1.0 && y in 0.0..1.0) x to y else null
}

private fun JSONObject.annotationPage(format: String): Int? {
    val page = optInt("page").takeIf { it > 0 }
    if (page != null || format != "EPUB") return page
    return optInt("position").takeIf { it > 0 }
}

private fun ReadingSessionEntity.session() =
    ReadingSession(
        id,
        bookId,
        readThroughId,
        startedAt,
        endedAt,
        activeSeconds,
        pagesTurned = pagesTurned,
        zoneOffsetSeconds = zoneOffsetSeconds,
        finalized = finalized,
        minimumSessionSeconds = minimumSessionSeconds,
    )
