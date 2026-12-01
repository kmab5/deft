package com.kmab.deft.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.kmab.deft.core.model.StatGroup
import com.kmab.deft.core.model.TrackingPreferences
import com.kmab.deft.core.model.YearReviewDetail
import com.kmab.deft.core.model.YearReviewMetric
import com.kmab.deft.core.model.YearReviewStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TrackingSettingsRepositoryTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun defaultsAndOffSurviveFreshStore() =
        runBlocking {
            val file = temp.newFolder().resolve("tracking.preferences_pb")
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val repository = TrackingSettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { file })
            assertEquals(TrackingPreferences(), repository.preferences.first())
            assertEquals(30, repository.preferences.first().minimumSessionSeconds)
            val changed =
                TrackingPreferences(null, 60, true, false, minimumSessionSeconds = 300).copy(
                    yearReviewStyle =
                        YearReviewStyle(
                            YearReviewMetric.PAGES,
                            books = false,
                            rhythm = false,
                            hiddenMetrics = setOf(YearReviewMetric.BOOKS),
                            hiddenDetails = setOf(YearReviewDetail.AUTHOR),
                            compact = true,
                        ),
                    annualBookGoal = 40,
                    dailyMinutesGoal = 20,
                    streakMinutes = 5,
                )
            repository.update { changed }
            repository.resetStats(setOf(StatGroup.TIME), 123L)
            repository.resetStats(setOf(StatGroup.STREAKS), 456L)
            scope.coroutineContext.job.cancelAndJoin()
            val reopenedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            try {
                val reopened =
                    TrackingSettingsRepository(PreferenceDataStoreFactory.create(scope = reopenedScope) { file })
                assertEquals(
                    changed.copy(statsResetAt = mapOf(StatGroup.TIME to 123L, StatGroup.STREAKS to 456L)),
                    reopened.preferences.first(),
                )
            } finally {
                reopenedScope.coroutineContext.job.cancelAndJoin()
            }
        }
}
