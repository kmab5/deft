package com.kmab.deft.feature.book

import com.kmab.deft.feature.celebrate.FinishMoment
import com.kmab.deft.tracking.PersonalRecords
import org.junit.Assert.assertEquals
import org.junit.Test

class MilestoneTest {
    @Test fun failedStatsReadStillAllowsAssessment() =
        kotlinx.coroutines.runBlocking {
            val result = milestoneOr(FinishMoment()) { throw java.io.IOException("prefs unavailable") }
            assertEquals("finished.", result.headline)
        }

    @Test fun recordsRequireAnImprovementAndFinishPriorityKeepsOtherAchievements() {
        val previous = PersonalRecords(300, 600, 150, 25.0, 6, 2)
        assertEquals(emptyList<String>(), newRecords(previous, previous))
        val records = newRecords(previous, previous.copy(longestStreak = 7, longestBookPages = 200))
        assertEquals(listOf("Longest book finished · 200 pages", "Longest streak · 7 days"), records)
        val moment = FinishMoment(series = listOf("North"), goal = 5, streak = 7, records = records)
        assertEquals("series finished.", moment.headline)
        assertEquals("North", moment.subtitle)
        assertEquals(
            listOf(
                "series finished · North",
                "goal reached · 5 books this year",
                "7 days in a row",
            ),
            moment.details,
        )
        assertEquals("goal reached.", moment.copy(series = emptyList()).headline)
        assertEquals("finished.", FinishMoment().headline)
    }
}
