package com.kmab.deft.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.kmab.deft.core.model.TrackingPreferences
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
                saved[STREAK] = value.streakMinutes
                saved[REFLOWABLE] = value.reflowableIdleMinutes ?: OFF
                saved[FIXED] = value.fixedLayoutIdleMinutes ?: OFF
                saved[INDICATOR] = value.showIndicator
                saved[CELEBRATIONS] = value.celebrations
                saved[MINIMUM_SESSION] = value.minimumSessionSeconds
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
                reflowableIdleMinutes = timeout(saved[REFLOWABLE], TrackingPreferences.DEFAULT_REFLOWABLE_MINUTES),
                fixedLayoutIdleMinutes = timeout(saved[FIXED], TrackingPreferences.DEFAULT_FIXED_MINUTES),
                annualBookGoal = saved[ANNUAL_GOAL]?.takeIf { it in TrackingPreferences.BOOK_GOAL_RANGE },
                dailyMinutesGoal = saved[DAILY_GOAL]?.takeIf { it in TrackingPreferences.MINUTES_PER_DAY_RANGE },
                streakMinutes = saved[STREAK]?.takeIf { it in TrackingPreferences.MINUTES_PER_DAY_RANGE } ?: 1,
                showIndicator = saved[INDICATOR] ?: false,
                celebrations = saved[CELEBRATIONS] ?: true,
                minimumSessionSeconds =
                    saved[MINIMUM_SESSION]?.takeIf { it in TrackingPreferences.MINIMUM_SESSION_RANGE }
                        ?: TrackingPreferences.DEFAULT_MINIMUM_SESSION_SECONDS,
            )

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
            val STREAK = intPreferencesKey("streak_minutes")
            val REFLOWABLE = intPreferencesKey("tracking_reflowable_idle_minutes")
            val FIXED = intPreferencesKey("tracking_fixed_layout_idle_minutes")
            val INDICATOR = booleanPreferencesKey("tracking_indicator")
            val CELEBRATIONS = booleanPreferencesKey("appearance_celebrations")
            val MINIMUM_SESSION = intPreferencesKey("tracking_minimum_session_seconds")
        }
    }
