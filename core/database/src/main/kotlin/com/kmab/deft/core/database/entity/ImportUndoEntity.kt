package com.kmab.deft.core.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "import_undo",
    foreignKeys = [
        ForeignKey(
            entity = BookEntity::class,
            parentColumns = ["contentHash"],
            childColumns = ["hash"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("hash")],
)
data class ImportUndoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val batch: String,
    val hash: String,
    val field: String,
    val label: String,
    val previous: String,
    val applied: String,
)
