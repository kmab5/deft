package com.kmab.deft.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey

@Entity(
    tableName = "book_identifiers",
    primaryKeys = ["bookId", "provider", "kind", "scope", "value"],
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class BookIdentifierEntity(
    val bookId: Long,
    val provider: String,
    val kind: String,
    val scope: String,
    val value: String,
)
