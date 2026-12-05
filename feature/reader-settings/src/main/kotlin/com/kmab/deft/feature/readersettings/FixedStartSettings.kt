package com.kmab.deft.feature.readersettings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.FixedFit
import com.kmab.deft.core.model.FixedStart
import com.kmab.deft.core.model.ReaderPreferences
import com.kmab.deft.core.model.fixedStart

@Composable
internal fun FixedStartSettings(
    preferences: ReaderPreferences,
    update: PreferenceUpdate,
) {
    var format by rememberSaveable { mutableStateOf(BookFormat.PDF) }
    val selectedFormat = format
    val start = preferences.fixedStart(selectedFormat, false)
    ReaderSettingGroup("defaults for new books") {
        Choices("format", listOf(BookFormat.PDF, BookFormat.DJVU, BookFormat.CBZ), format, { it.displayName }) {
            format = it
        }
        SettingDivider()
        Choices("opening mode", listOf(false, true), start.continuous, { if (it) "continuous" else "paged" }) { mode ->
            update { current ->
                val choice = FixedStart(mode, current.fixedStart(selectedFormat, false).fit)
                current.copy(fixedDefaults = current.fixedDefaults + (selectedFormat to choice))
            }
        }
        SettingDivider()
        Choices("fit", FixedFit.entries, start.fit, {
            when (it) {
                FixedFit.PAGE -> "whole page"
                FixedFit.WIDTH -> "width"
                FixedFit.HEIGHT -> "height"
            }
        }) { fit ->
            update { current ->
                val choice = FixedStart(current.fixedStart(selectedFormat, false).continuous, fit)
                current.copy(fixedDefaults = current.fixedDefaults + (selectedFormat to choice))
            }
        }
    }
}
