package com.kmab.deft.feature.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kmab.deft.core.datastore.TrackingSettingsRepository
import com.kmab.deft.core.model.YearReviewStyle
import com.kmab.deft.tracking.StatsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

@HiltViewModel
internal class StatsViewModel
    @Inject
    constructor(
        repository: StatsRepository,
        private val settings: TrackingSettingsRepository,
    ) : ViewModel() {
        val history = repository.observe()
        val preferences = settings.preferences

        private val reviewWrites = Mutex()

        suspend fun saveReviewStyle(style: YearReviewStyle) {
            // A dismissed or recreated review must not cancel an accepted preference edit.
            viewModelScope
                .async(start = CoroutineStart.UNDISPATCHED) {
                    reviewWrites.withLock { settings.update { it.copy(yearReviewStyle = style) } }
                }.await()
        }
    }
