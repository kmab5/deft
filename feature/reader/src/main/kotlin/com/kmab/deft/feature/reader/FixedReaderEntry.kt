package com.kmab.deft.feature.reader

internal data class FixedReaderEntry(
    val title: String,
    val page: Int,
    val bookmark: Boolean,
    val x: Float? = null,
    val y: Float? = null,
    val noteId: Long? = null,
)
