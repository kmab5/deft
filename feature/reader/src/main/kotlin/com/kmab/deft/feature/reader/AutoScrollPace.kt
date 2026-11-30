package com.kmab.deft.feature.reader

/** A custom interval covers one viewport. A measured interval covers one publication position. */
internal data class AutoScrollPace(
    val seconds: Double,
    val chapterPositions: Int? = null,
)
