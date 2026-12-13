package com.kmab.deft.data.exchange

import com.kmab.deft.core.database.dao.OrganizationDao
import com.kmab.deft.core.database.entity.CategoryTypeEntity
import com.kmab.deft.core.database.entity.CategoryTypeLinkEntity
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

internal data class ImportedCategoryDetails(
    val types: Set<String>,
    val rating: Double?,
)

internal class CategoryDetailsWriter(
    private val dao: OrganizationDao,
) {
    private val applied = mutableSetOf<Pair<Long, ImportedCategoryDetails>>()
    private val typeIds = mutableMapOf<String, Long>()

    suspend fun merge(
        id: Long,
        details: ImportedCategoryDetails?,
    ) {
        if (details == null || !applied.add(id to details)) return
        if (details.types.isNotEmpty()) {
            if (typeIds.isEmpty()) {
                dao.ensureSeries()
                typeIds.putAll(dao.types().associate { it.normalizedName to it.id })
            }
            val links =
                details.types.map { name ->
                    val key = name.lowercase()
                    val type =
                        typeIds.getOrPut(
                            key,
                        ) { dao.insertType(CategoryTypeEntity(name = name, normalizedName = key)) }
                    CategoryTypeLinkEntity(id, type)
                }
            dao.insertTypeLinks(links)
        }
        if (details.rating != null) {
            val category = requireNotNull(dao.category(id))
            if (category.ratingOverride == null) dao.updateCategory(category.copy(ratingOverride = details.rating))
        }
    }
}

internal fun categoryDetails(category: JsonObject): ImportedCategoryDetails {
    val types =
        readPart("Invalid category type.") {
            category
                .array("types")
                .map {
                    val type =
                        it.jsonPrimitive.content
                            .replace(Regex("[\\s\\p{Z}]+"), " ")
                            .trim()
                    require(it.jsonPrimitive.isString && type.isNotEmpty() && type.length <= ImportBook.CATEGORY_LIMIT)
                    type
                }.toSet()
        }
    return ImportedCategoryDetails(types, readPart("Invalid category rating.") { category.rating("ratingOverride") })
}
