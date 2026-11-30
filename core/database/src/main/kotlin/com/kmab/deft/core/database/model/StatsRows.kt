package com.kmab.deft.core.database.model

import com.kmab.deft.core.model.BookFormat

data class StatsBookRow(
    val id: Long,
    val title: String,
    val format: BookFormat,
    val pageCount: Int?,
    val totalProgression: Double,
    val rating: Double?,
    val coverPath: String?,
)

data class StatsAuthorRow(
    val bookId: Long,
    val name: String,
)
