package com.kmab.deft.feature.book

import com.kmab.deft.tracking.PersonalRecords
import com.kmab.deft.tracking.StatsSummary

internal data class SessionMilestones(
    val streak: Int?,
    val records: List<String>,
)

internal fun newMilestones(
    before: StatsSummary,
    after: StatsSummary,
): SessionMilestones =
    SessionMilestones(
        STREAK_MILESTONES.lastOrNull { it > before.currentStreak && it <= after.currentStreak },
        newRecords(before.records, after.records),
    )

internal fun newRecords(
    before: PersonalRecords,
    after: PersonalRecords,
): List<String> =
    buildList {
        if (after.longestSessionSeconds > before.longestSessionSeconds) add("longest session")
        if (after.busiestDaySeconds > before.busiestDaySeconds) add("most time in a day")
        if (after.longestBookPages > before.longestBookPages) add("longest book finished")
        if ((after.fastestPagesPerHour ?: 0.0) > (before.fastestPagesPerHour ?: 0.0)) add("fastest finish")
        if (after.longestStreak > before.longestStreak) add("longest streak")
        if (after.mostBooksInMonth > before.mostBooksInMonth) add("most books in a month")
    }

@Suppress("MagicNumber") // Product milestones from visual design §8.2.
private val STREAK_MILESTONES = listOf(7, 30, 100, 365)

/** A supplementary stats read may fail after the reader has already saved the session. */
internal suspend fun <T> milestoneOr(
    fallback: T,
    read: suspend () -> T,
): T =
    try {
        read()
    } catch (_: java.io.IOException) {
        fallback
    } catch (_: android.database.sqlite.SQLiteException) {
        fallback
    }
