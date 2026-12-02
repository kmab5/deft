package com.kmab.deft.data.exchange

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class ExportViewModel
    @Inject
    constructor(
        val repository: ExportRepository,
    ) : ViewModel()
