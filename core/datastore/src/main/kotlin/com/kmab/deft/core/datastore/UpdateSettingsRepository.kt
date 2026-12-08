package com.kmab.deft.core.datastore

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Whether Deft looks for a new release when it opens. Device-specific, so it stays out of backups. */
@Singleton
class UpdateSettingsRepository
    @Inject
    constructor(
        private val store: DataStore<Preferences>,
    ) {
        val checkUpdatesAtLaunch =
            store.data
                .map { saved -> saved[CHECK_AT_LAUNCH] ?: true }
                .catch { failure ->
                    if (failure !is IOException) throw failure
                    Log.w("UpdateSettings", "Couldn't load the update setting.", failure)
                    emit(true)
                }.distinctUntilChanged()

        suspend fun setCheckUpdatesAtLaunch(enabled: Boolean) {
            store.edit { it[CHECK_AT_LAUNCH] = enabled }
        }

        private companion object {
            val CHECK_AT_LAUNCH = booleanPreferencesKey("updates_check_at_launch")
        }
    }
