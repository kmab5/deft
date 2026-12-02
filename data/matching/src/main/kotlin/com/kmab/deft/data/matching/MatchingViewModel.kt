package com.kmab.deft.data.matching

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
internal class MatchingViewModel
    @Inject
    constructor(
        val repository: MatchingRepository,
    ) : ViewModel()
