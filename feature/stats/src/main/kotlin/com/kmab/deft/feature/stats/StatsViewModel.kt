package com.kmab.deft.feature.stats

import androidx.lifecycle.ViewModel
import com.kmab.deft.core.datastore.TrackingSettingsRepository
import com.kmab.deft.tracking.StatsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class StatsViewModel
    @Inject
    constructor(
        repository: StatsRepository,
        settings: TrackingSettingsRepository,
    ) : ViewModel() {
        val history = repository.observe()
        val preferences = settings.preferences
    }
