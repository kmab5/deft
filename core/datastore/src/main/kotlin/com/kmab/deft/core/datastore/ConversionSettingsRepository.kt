package com.kmab.deft.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

data class ConversionPreferences(
    val prepareInBackground: Boolean = true,
    val limitMiB: Int = DEFAULT_LIMIT,
) {
    companion object {
        const val DEFAULT_LIMIT = 1024
        val limits = listOf(128, 256, 512, DEFAULT_LIMIT, 2048, 4096)
    }
}

@Singleton
class ConversionSettingsRepository
    @Inject
    constructor(
        private val store: DataStore<Preferences>,
    ) {
        val preferences =
            store.data
                .map { values ->
                    ConversionPreferences(
                        prepareInBackground = values[BACKGROUND] ?: true,
                        limitMiB =
                            values[LIMIT]?.takeIf { it in ConversionPreferences.limits }
                                ?: ConversionPreferences.DEFAULT_LIMIT,
                    )
                }.distinctUntilChanged()

        suspend fun setBackground(enabled: Boolean) {
            store.edit { it[BACKGROUND] = enabled }
        }

        suspend fun setLimit(limitMiB: Int) {
            require(limitMiB in ConversionPreferences.limits)
            store.edit { it[LIMIT] = limitMiB }
        }

        private companion object {
            val BACKGROUND = booleanPreferencesKey("conversion_background")
            val LIMIT = intPreferencesKey("conversion_limit_mib")
        }
    }
