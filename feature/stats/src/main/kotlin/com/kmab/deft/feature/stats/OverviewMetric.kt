package com.kmab.deft.feature.stats

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.tracking.StatsSummary

internal enum class OverviewMetric(
    val label: String,
    val icon: ImageVector,
) {
    TIME("time read", DeftActionIcons.History),
    BOOKS("finished", DeftActionIcons.Finished),
    PAGES("pages read", DeftActionIcons.Reading),
    STREAK("current streak", DeftActionIcons.Streak),
    LONGEST_STREAK("longest streak", DeftActionIcons.Streak),
    ;

    fun value(summary: StatsSummary) =
        when (this) {
            TIME -> duration(summary.activeSeconds)
            BOOKS -> summary.finished.toString()
            PAGES -> summary.pages.toString()
            STREAK -> days(summary.currentStreak)
            LONGEST_STREAK -> days(summary.longestStreak)
        }

    @Composable
    fun ink(): Color =
        when (this) {
            BOOKS -> LocalDeftColors.current.finishedText
            STREAK, LONGEST_STREAK -> LocalDeftColors.current.pausedText
            else -> LocalDeftColors.current.accentText
        }
}
