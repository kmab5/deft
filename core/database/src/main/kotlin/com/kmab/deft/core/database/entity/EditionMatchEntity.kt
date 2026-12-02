package com.kmab.deft.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Entity(
    tableName = "edition_matches",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class EditionMatchEntity(
    @PrimaryKey val bookId: Long,
    val editionId: String,
    val workId: String,
    val canonicalTitle: String,
    val canonicalAuthors: String,
    val isbn10: String?,
    val isbn13: String?,
    val year: String?,
    val coverId: Long?,
)
