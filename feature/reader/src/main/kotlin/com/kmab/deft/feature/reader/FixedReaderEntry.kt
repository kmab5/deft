package com.kmab.deft.feature.reader

import com.kmab.deft.core.model.HighlightColor

internal data class FixedReaderEntry(
    val title: String,
    val page: Int,
    val bookmark: Boolean,
    val x: Float? = null,
    val y: Float? = null,
    val noteId: Long? = null,
    val color: HighlightColor = HighlightColor.PURPLE,
)
