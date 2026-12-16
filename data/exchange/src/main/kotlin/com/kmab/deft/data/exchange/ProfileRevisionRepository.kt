package com.kmab.deft.data.exchange

import androidx.room.withTransaction
import com.kmab.deft.core.database.AppDatabase
import com.kmab.deft.core.database.entity.CategoryAutoFillExclusionEntity
import com.kmab.deft.core.database.entity.CategoryEntity
import com.kmab.deft.core.database.entity.CategoryMemberEntity
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.Instant
import java.util.UUID
import javax.inject.Inject

internal class ProfileRevisionRepository
    @Inject
    constructor(
        private val db: AppDatabase,
    ) {
        suspend fun preview(
            original: ProfileRevision?,
            edited: ProfileRevision,
        ) = db.withTransaction { revisionReview(original, edited, db.localRevision()) }

        suspend fun apply(
            review: RevisionReview,
            selected: Set<RevisionChange>,
        ) = db.withTransaction {
            require(selected.isNotEmpty() && selected.none { it.conflict }) { "Select changes without conflicts." }
            val fresh = revisionReview(review.original, review.edited, db.localRevision()).changes.toSet()
            require(fresh.containsAll(selected)) { "Library changed. Preview the profiles again." }
            val batch = UUID.randomUUID().toString()
            val metadata = RevisionMetadata(db)
            val categories = RevisionCategories(db)
            selected.forEach {
                if (it.field ==
                    CATEGORY
                ) {
                    categories.replace(it.key, it.incoming.jsonObject)
                } else {
                    metadata.apply(it, batch)
                }
            }
        }

        suspend fun history() = db.matchingDao().importHistory()

        suspend fun undoPreview() =
            db.withTransaction {
                val entries = history()
                if (entries.isEmpty()) return@withTransaction emptyList<UndoPreview>()
                val names = db.organizationDao().authors().associate { it.id to it.name }
                val extracted =
                    db
                        .organizationDao()
                        .authorLinks()
                        .filterNot { it.overridden }
                        .sortedWith(compareBy({ it.position }, { it.authorId }))
                        .groupBy { it.bookId }
                val books = mutableMapOf<String, Pair<Long, String>>()
                db.openHelper.readableDatabase.query("SELECT contentHash,id,title FROM books").use { cursor ->
                    while (cursor.moveToNext()) books[cursor.getString(0)] = cursor.getLong(1) to cursor.getString(2)
                }
                entries.map { row ->
                    val book = books[row.hash]
                    val fileAuthors =
                        extracted[book?.first].orEmpty().mapNotNull {
                            it.creditName ?: names[it.authorId]
                        }
                    row.preview(names, book?.second ?: row.label, fileAuthors)
                }
            }

        suspend fun revert(ids: Set<Long>): Pair<Int, Int> =
            db.withTransaction {
                val metadata = RevisionMetadata(db)
                val entries = history().filter { it.id in ids }
                val reverted = entries.count { metadata.revert(it) }
                reverted to (entries.size - reverted)
            }
    }

private class RevisionCategories(
    private val db: AppDatabase,
) {
    private val dao = db.organizationDao()
    private val details = CategoryDetailsWriter(dao)
    private val now = Instant.now()
    private val bookIds = mutableMapOf<String, Long>()

    suspend fun replace(
        name: String,
        changes: JsonObject,
    ) {
        val category = dao.categories().singleOrNull { it.name == name } ?: CategoryEntity(name = name, createdAt = now)
        val id = if (category.id == 0L) dao.insertCategory(category) else category.id
        changes[MEMBERS]?.let { replaceMembers(id, it.jsonObject) }
        changes[TYPES]?.let {
            val types = it.jsonArray.map { type -> type.jsonPrimitive.content }.toSet()
            dao.clearTypes(id)
            details.merge(id, ImportedCategoryDetails(types, null))
            if (types.none { type -> type.equals("Series", ignoreCase = true) }) {
                dao.clearSeriesAliases(id)
                if (category.autoCreated) dao.updateCategory(category.copy(autoCreated = false))
            }
        }
    }

    private suspend fun replaceMembers(
        id: Long,
        values: JsonObject,
    ) {
        val desired =
            values.entries.associate { (hash, position) ->
                bookIds.getOrPut(hash) { requireNotNull(db.bookDao().findByHash(hash)).id } to
                    position.jsonPrimitive.double
            }
        val members = dao.members(id).associateBy { it.bookId }
        val removed = members.keys - desired.keys
        removed.forEach { dao.deleteMember(id, it) }
        dao.insertExclusions(removed.map { CategoryAutoFillExclusionEntity(id, it) })
        val updated =
            desired.mapNotNull { (book, position) ->
                val old = members[book]
                if (old?.position == position) return@mapNotNull null
                dao.clearExclusion(id, book)
                old?.copy(position = position, suggested = false)
                    ?: CategoryMemberEntity(id, book, position, false, now)
            }
        dao.putMembers(updated)
    }
}
