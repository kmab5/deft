package com.kmab.deft.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.kmab.deft.core.model.StatGroup
import com.kmab.deft.core.model.TrackingPreferences
import com.kmab.deft.core.model.YearReviewDetail
import com.kmab.deft.core.model.YearReviewMetric
import com.kmab.deft.core.model.YearReviewStyle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TrackingSettingsRepository
    @Inject
    constructor(
        private val store: DataStore<Preferences>,
    ) {
        val preferences = store.data.map(::decode).distinctUntilChanged()

        suspend fun update(transform: (TrackingPreferences) -> TrackingPreferences) {
            store.edit { saved ->
                val value = transform(decode(saved))
                value.annualBookGoal?.let { saved[ANNUAL_GOAL] = it } ?: saved.remove(ANNUAL_GOAL)
                value.dailyMinutesGoal?.let { saved[DAILY_GOAL] = it } ?: saved.remove(DAILY_GOAL)
                saved[COMPACT_YEAR] = value.yearReviewStyle.compact
                saved[REVIEW_FEATURE] = value.yearReviewStyle.featured.name
                saved[HIDDEN_METRICS] =
                    value.yearReviewStyle.hiddenMetrics
                        .map { it.name }
                        .toSet()
                saved[HIDDEN_DETAILS] =
                    value.yearReviewStyle.hiddenDetails
                        .map { it.name }
                        .toSet()
                saved[REVIEW_BOOKS] = value.yearReviewStyle.books
                saved[REVIEW_RHYTHM] = value.yearReviewStyle.rhythm
                saved[STREAK] = value.streakMinutes
                saved[REFLOWABLE] = value.reflowableIdleMinutes ?: OFF
                saved[FIXED] = value.fixedLayoutIdleMinutes ?: OFF
                saved[INDICATOR] = value.showIndicator
                saved[CELEBRATIONS] = value.celebrations
                saved[MINIMUM_SESSION] = value.minimumSessionSeconds
            }
        }

        suspend fun resetStats(
            groups: Set<StatGroup>,
            at: Long = System.currentTimeMillis(),
        ) {
            if (groups.isEmpty()) return
            store.edit { saved ->
                groups.forEach { saved[resetKey(it)] = at }
                if (StatGroup.FINISHES in groups) {
                    saved
                        .asMap()
                        .keys
                        .filter { it.name.startsWith("achieved_book_goal_") }
                        .forEach { saved.remove(it) }
                }
            }
        }

        /** Recreating the same finish sheet can restore its goal moment. A second finish cannot replay it. */
        suspend fun claimAnnualGoal(
            year: Int,
            readThroughId: Long,
        ): Boolean {
            val key =
                androidx.datastore.preferences.core
                    .longPreferencesKey("achieved_book_goal_$year")
            return store.edit { saved -> if (key !in saved) saved[key] = readThroughId }[key] == readThroughId
        }

        private fun decode(saved: Preferences) =
            TrackingPreferences(
                yearReviewStyle =
                    YearReviewStyle(
                        YearReviewMetric.entries.firstOrNull { it.name == saved[REVIEW_FEATURE] }
                            ?: YearReviewMetric.TIME,
                        saved[REVIEW_BOOKS] ?: true,
                        saved[REVIEW_RHYTHM] ?: true,
                        YearReviewMetric.entries.filter { it.name in saved[HIDDEN_METRICS].orEmpty() }.toSet(),
                        YearReviewDetail.entries.filter { it.name in saved[HIDDEN_DETAILS].orEmpty() }.toSet(),
                        compact = saved[COMPACT_YEAR] ?: false,
                    ),
                reflowableIdleMinutes = timeout(saved[REFLOWABLE], TrackingPreferences.DEFAULT_REFLOWABLE_MINUTES),
                fixedLayoutIdleMinutes = timeout(saved[FIXED], TrackingPreferences.DEFAULT_FIXED_MINUTES),
                statsResetAt =
                    StatGroup.entries
                        .mapNotNull { group ->
                            saved[resetKey(group)]?.let { group to it }
                        }.toMap(),
                annualBookGoal = saved[ANNUAL_GOAL]?.takeIf { it in TrackingPreferences.BOOK_GOAL_RANGE },
                dailyMinutesGoal = saved[DAILY_GOAL]?.takeIf { it in TrackingPreferences.MINUTES_PER_DAY_RANGE },
                streakMinutes = saved[STREAK]?.takeIf { it in TrackingPreferences.MINUTES_PER_DAY_RANGE } ?: 1,
                showIndicator = saved[INDICATOR] ?: false,
                celebrations = saved[CELEBRATIONS] ?: true,
                minimumSessionSeconds =
                    saved[MINIMUM_SESSION]?.takeIf { it in TrackingPreferences.MINIMUM_SESSION_RANGE }
                        ?: TrackingPreferences.DEFAULT_MINIMUM_SESSION_SECONDS,
            )

        private fun resetKey(group: StatGroup) = longPreferencesKey("stats_reset_${group.name}")

        private fun timeout(
            value: Int?,
            fallback: Int,
        ): Int? =
            when (value) {
                OFF -> null
                in 1..TrackingPreferences.MAX_IDLE_MINUTES -> value
                else -> fallback
            }

        private companion object {
            const val OFF = 0
            val ANNUAL_GOAL = intPreferencesKey("annual_book_goal")
            val DAILY_GOAL = intPreferencesKey("daily_reading_goal")
            val HIDDEN_METRICS = stringSetPreferencesKey("year_review_hidden_metrics")
            val HIDDEN_DETAILS = stringSetPreferencesKey("year_review_hidden_details")
            val COMPACT_YEAR = booleanPreferencesKey("compact_year_heatmap")
            val REVIEW_FEATURE = stringPreferencesKey("year_review_featured_metric")
            val REVIEW_BOOKS = booleanPreferencesKey("year_review_books")
            val REVIEW_RHYTHM = booleanPreferencesKey("year_review_rhythm")
            val STREAK = intPreferencesKey("streak_minutes")
            val REFLOWABLE = intPreferencesKey("tracking_reflowable_idle_minutes")
            val FIXED = intPreferencesKey("tracking_fixed_layout_idle_minutes")
            val INDICATOR = booleanPreferencesKey("tracking_indicator")
            val CELEBRATIONS = booleanPreferencesKey("appearance_celebrations")
            val MINIMUM_SESSION = intPreferencesKey("tracking_minimum_session_seconds")
        }
    }
