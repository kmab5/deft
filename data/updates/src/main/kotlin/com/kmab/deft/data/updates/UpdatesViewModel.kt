package com.kmab.deft.data.updates

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kmab.deft.core.datastore.UpdateSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
internal class UpdatesViewModel
    @Inject
    constructor(
        val repository: UpdateRepository,
        private val settings: UpdateSettingsRepository,
    ) : ViewModel() {
        val checkAtLaunch = settings.checkUpdatesAtLaunch

        fun setCheckAtLaunch(enabled: Boolean) {
            viewModelScope.launch { settings.setCheckUpdatesAtLaunch(enabled) }
        }
    }
