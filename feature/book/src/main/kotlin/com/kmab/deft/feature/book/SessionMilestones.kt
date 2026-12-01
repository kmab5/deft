package com.kmab.deft.feature.book

import com.kmab.deft.tracking.PersonalRecords
import com.kmab.deft.tracking.StatsSummary
import kotlin.math.roundToInt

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
        if (after.longestSessionSeconds > before.longestSessionSeconds) {
            add("Longest session · ${durationLabel(after.longestSessionSeconds)}")
        }
        if (after.busiestDaySeconds > before.busiestDaySeconds) {
            add("Most time in a day · ${durationLabel(after.busiestDaySeconds)}")
        }
        if (after.longestBookPages > before.longestBookPages) {
            add("Longest book finished · ${after.longestBookPages} pages")
        }
        after.fastestPagesPerHour?.takeIf { it > (before.fastestPagesPerHour ?: 0.0) }?.let {
            add("Fastest finish · ${it.roundToInt()} pages/h")
        }
        if (after.longestStreak > before.longestStreak) {
            add("Longest streak · ${after.longestStreak} ${if (after.longestStreak == 1) "day" else "days"}")
        }
        if (after.mostBooksInMonth > before.mostBooksInMonth) {
            add("Most books in a month · ${after.mostBooksInMonth}")
        }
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
