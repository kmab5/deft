package com.kmab.deft.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey

@Entity(
    tableName = "author_catalog_names",
    primaryKeys = ["authorId", "catalog"],
    foreignKeys = [
        ForeignKey(
            entity = AuthorEntity::class,
            parentColumns = ["id"],
            childColumns = ["authorId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class AuthorCatalogNameEntity(
    val authorId: Long,
    val catalog: String,
    val name: String,
)
