package com.kmab.deft.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kmab.deft.core.datastore.ConversionSettingsRepository
import com.kmab.deft.library.scanner.ConversionCache
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

@HiltViewModel
internal class ConversionStorageViewModel
    @Inject
    constructor(
        private val settings: ConversionSettingsRepository,
        private val cache: ConversionCache,
    ) : ViewModel() {
        val preferences = settings.preferences
        val size = MutableStateFlow<Long?>(null)
        val reclaimable = MutableStateFlow(0L)
        val errors = MutableSharedFlow<String>()

        fun refresh() = change { }

        fun background(enabled: Boolean) = change { settings.setBackground(enabled) }

        fun limit(mib: Int) =
            change {
                settings.setLimit(mib)
                cache.trim(mib * BYTES_PER_MIB)
            }

        fun clear() = change { cache.clear() }

        private fun change(action: suspend () -> Unit) =
            viewModelScope.launch {
                try {
                    action()
                    reclaimable.value = cache.reclaimableBytes()
                    size.value = cache.sizeBytes()
                } catch (_: IOException) {
                    errors.emit("Storage could not be updated. Check available space and try again.")
                }
            }
    }

private const val BYTES_PER_MIB = 1_048_576L
