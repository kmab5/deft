package com.kmab.deft.data.exchange

import androidx.room.withTransaction
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.CategoryEntity
import com.kmab.deft.core.database.entity.CategoryMemberEntity
import com.kmab.deft.core.database.entity.ReadThroughEntity
import com.kmab.deft.core.model.ReadThroughOutcome
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

internal class ReadingImportRepository
    @Inject
    constructor(
        private val db: AppDatabase,
    ) {
        suspend fun preview(file: ReadingImportFile): ImportPreview =
            db.withTransaction {
                val index = ImportIndex(db.importLibrary())
                ImportPreview(file, index.library, file.books.map(index::match))
            }

        suspend fun apply(
            preview: ImportPreview,
            choices: Map<Int, ImportDecision>,
        ): Int =
            db.withTransaction {
                require(choices.isNotEmpty()) { "Choose at least one book." }
                require(
                    !preview.duplicateTargets(choices),
                ) { "Choose each local book only once." }
                val library = ImportIndex(db.importLibrary())
                val targets = library.library.associateBy { it.id }
                val original = preview.library.associateBy { it.id }
                val now = Instant.now()
                val history = ImportedHistory(db, now)
                val categories = ImportCategories(db, now)
                for ((index, choice) in choices) {
                    currentCoroutineContext().ensureActive()
                    val source = preview.rows[index].source
                    val target =
                        if (choice.id == null) {
                            require(preview.rows[index].canCreate) { "Only a new profile file hash can create a book." }
                            db.addUnavailable(source, now)
                        } else {
                            requireNotNull(targets[choice.id]).also {
                                require(original[choice.id] == it) { "Your library changed. Preview the file again." }
                            }
                        }
                    val candidates = library.match(source).candidates.map { it.id }
                    require(candidates == preview.rows[index].candidates.map { it.id }) {
                        "Matching books changed. Preview the file again."
                    }
                    history.merge(target, source, choice.useIncoming)
                    mergeAssessment(target, source, choice.useIncoming)
                    categories.add(target.id, source.categories)
                    importAnnotations(db, target, source, choice.useIncoming, now)
                }
                choices.size
            }

        private suspend fun mergeAssessment(
            target: ImportTarget,
            source: ImportBook,
            incoming: Boolean,
        ) {
            val dao = db.bookDao()
            val local = requireNotNull(dao.getById(target.id))
            val override = importedOverride(source, target, incoming)
            val review =
                if (source.review != null &&
                    (incoming || local.review.isNullOrBlank())
                ) {
                    source.review
                } else {
                    local.review
                }
            val unrated = target.rating == null && target.review == null && target.reads.isEmpty()
            val allowFavorite = incoming || (unrated && !local.favorite)
            val favorite =
                if (source.favorite != null && allowFavorite) {
                    source.favorite
                } else {
                    local.favorite
                }
            dao.update(local.copy(ratingOverride = override, review = review, favorite = favorite))
            db.trackingDao().refreshRating(local.id)
        }

        private fun importedOverride(
            source: ImportBook,
            target: ImportTarget,
            incoming: Boolean,
        ): Double? =
            when {
                source.rating == null -> target.ratingOverride
                source.explicitRating && (incoming || target.rating == null) -> source.rating
                incoming && !source.explicitRating -> null
                else -> target.ratingOverride
            }
    }

private class ImportedHistory(
    private val db: AppDatabase,
    private val now: Instant,
) {
    // The tracker uses largest ID for current state. Historical imports must leave existing session/read IDs intact.
    private var historicalId: Long =
        db.openHelper.readableDatabase.query("SELECT MIN(id) FROM read_throughs").use {
            it.moveToFirst()
            minOf(0L, it.getLong(0)) - 1
        }

    suspend fun merge(
        target: ImportTarget,
        source: ImportBook,
        incoming: Boolean,
    ) {
        val local = target.reads.toMutableList()
        val latest = local.maxByOrNull { it.id }
        val seen = mutableSetOf<Long>()
        val dated = source.attempts.sortedBy { it.startedAt }
        val historyOnly = mutableListOf<ReadThroughEntity>()
        for (attempt in dated) {
            val existing = attempt.findExisting(local.filterNot { it.id in seen })
            if (existing != null) {
                seen += existing.id
                updateAttempt(existing, attempt, incoming)
                continue
            }
            val read = attempt.entity(target.id)
            if (latest != null && (!incoming || read.startedAt < latest.startedAt)) {
                historyOnly.add(read)
            } else {
                val id = db.trackingDao().insertReadThrough(read)
                local.add(read.copy(id = id))
                seen += id
            }
        }
        historyOnly.asReversed().forEach { db.trackingDao().insertReadThrough(it.copy(id = historicalId--)) }
        addUndatedState(target, source, incoming)
    }

    private suspend fun addUndatedState(
        target: ImportTarget,
        source: ImportBook,
        incoming: Boolean,
    ) {
        val status = source.state?.outcome() ?: return
        val latest = target.reads.maxByOrNull { it.id }
        val keepLocal = latest != null && (!incoming || latest.outcome == status)
        if (keepLocal || source.attempts.any { it.outcome == status }) return
        val end = if (status == ReadThroughOutcome.FINISHED || status == ReadThroughOutcome.ABANDONED) now else null
        db.trackingDao().insertReadThrough(ImportedAttempt(now, end, status).entity(target.id))
    }

    private fun ImportedAttempt.findExisting(reads: List<ReadThroughEntity>): ReadThroughEntity? =
        reads.firstOrNull { matches(it) } ?: if (dayPrecision) {
            null
        } else {
            reads.singleOrNull { it.startedAt.toEpochMilli() == startedAt?.toEpochMilli() }
        }

    private suspend fun updateAttempt(
        existing: ReadThroughEntity,
        attempt: ImportedAttempt,
        incoming: Boolean,
    ) {
        val rating = if (incoming || existing.rating == null) attempt.rating ?: existing.rating else existing.rating
        val updated =
            if (incoming && !attempt.dayPrecision) {
                existing.copy(outcome = attempt.outcome, endedAt = attempt.endedAt, rating = rating)
            } else {
                existing.copy(rating = rating)
            }
        if (updated != existing) db.trackingDao().updateReadThrough(updated)
    }

    private fun ImportedAttempt.entity(id: Long): ReadThroughEntity {
        val start = startedAt ?: endedAt ?: now
        return ReadThroughEntity(
            bookId = id,
            startedAt = start,
            endedAt = endedAt,
            outcome = outcome,
            rating = rating,
            endZoneOffsetSeconds = endedAt?.atZone(ZoneId.systemDefault())?.offset?.totalSeconds,
        )
    }

    private fun ImportedAttempt.matches(read: ReadThroughEntity): Boolean {
        if (outcome != read.outcome) return false
        return if (dayPrecision) {
            val endMatches = endedAt?.day() == read.endedAt?.day()
            val finishOnly = startedAt == endedAt && endedAt != null
            endMatches && (startedAt?.day() == read.startedAt.day() || finishOnly)
        } else {
            startedAt?.toEpochMilli() == read.startedAt.toEpochMilli() &&
                endedAt?.toEpochMilli() == read.endedAt?.toEpochMilli()
        }
    }

    private fun Instant.day() = atZone(ZoneId.systemDefault()).toLocalDate()
}

private class ImportCategories(
    private val db: AppDatabase,
    private val now: Instant,
) {
    private val byName = mutableMapOf<String, List<CategoryEntity>>()
    private var loaded = false
    private val memberships = mutableMapOf<Long, MutableMap<Long, CategoryMemberEntity>>()

    suspend fun add(
        id: Long,
        names: Map<String, Double?>,
    ) {
        if (names.isEmpty()) return
        val dao = db.organizationDao()
        if (!loaded) {
            byName.putAll(dao.categories().groupBy { it.name.lowercase() })
            loaded = true
        }
        for ((name, position) in names) {
            val key = name.lowercase()
            val categories = byName[key].orEmpty()
            require(categories.size <= 1) { "More than one local category is named $name. Rename one first." }
            val category =
                categories.singleOrNull() ?: CategoryEntity(name = name, createdAt = now).let {
                    it.copy(id = dao.insertCategory(it)).also { created -> byName[key] = listOf(created) }
                }
            val members =
                memberships.getOrPut(
                    category.id,
                ) { dao.members(category.id).associateBy { it.bookId }.toMutableMap() }
            if (id !in members) {
                val order = position ?: ((members.values.maxOfOrNull { it.position } ?: 0.0) + 1)
                val member = CategoryMemberEntity(category.id, id, order, false, now)
                dao.putMembers(listOf(member))
                members[id] = member
            }
        }
    }
}
