package com.kmab.deft.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey

@Entity(
    tableName = "book_contributors",
    primaryKeys = ["bookId", "position"],
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["id"],
            childColumns = ["bookId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class BookContributorEntity(
    val bookId: Long,
    val position: Int,
    val role: String,
    val name: String,
)
