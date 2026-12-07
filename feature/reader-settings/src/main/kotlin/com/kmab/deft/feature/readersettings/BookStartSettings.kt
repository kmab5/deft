package com.kmab.deft.feature.readersettings

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.kmab.deft.core.model.BookFormat
import com.kmab.deft.core.model.FixedFit
import com.kmab.deft.core.model.FixedStart
import com.kmab.deft.core.model.LayoutKind
import com.kmab.deft.core.model.ReaderPreferences
import com.kmab.deft.core.model.TxtOptions
import com.kmab.deft.core.model.fixedStart
import java.nio.charset.Charset

@Composable
internal fun BookStartSettings(
    preferences: ReaderPreferences,
    update: PreferenceUpdate,
) {
    var format by rememberSaveable { mutableStateOf(BookFormat.PDF) }
    val selectedFormat = format
    ReaderSettingGroup("defaults for new books") {
        for ((index, formats) in BookFormat.entries.chunked(FORMATS_PER_ROW).withIndex()) {
            Choices(if (index == 0) "format" else "", formats, format, { it.displayName }) { format = it }
        }
        SettingDivider()
        if (selectedFormat.layout == LayoutKind.FIXED) {
            FixedOpeningChoices(preferences, selectedFormat, update)
        } else {
            val mode = preferences.reflowDefaults[selectedFormat]
            Choices("opening mode", listOf(null, false, true), mode, {
                when (it) {
                    null -> "shared"
                    true -> "scroll"
                    false -> "paged"
                }
            }) { selected ->
                update {
                    val starts = it.reflowDefaults
                    val choices =
                        if (selected == null) starts - selectedFormat else starts + (selectedFormat to selected)
                    it.copy(reflowDefaults = choices)
                }
            }
            if (selectedFormat == BookFormat.TXT) TxtOpeningChoices(preferences.txtDefaults, update)
        }
    }
}

@Composable
private fun FixedOpeningChoices(
    preferences: ReaderPreferences,
    format: BookFormat,
    update: PreferenceUpdate,
) {
    val start = preferences.fixedStart(format, false)

    fun change(transform: (FixedStart) -> FixedStart) {
        update { current ->
            val old = current.fixedDefaults[format] ?: FixedStart(start.continuous, start.fit)
            current.copy(fixedDefaults = current.fixedDefaults + (format to transform(old)))
        }
    }
    Choices("opening mode", listOf(false, true), start.continuous, { if (it) "continuous" else "paged" }) { mode ->
        change { it.copy(continuous = mode) }
    }
    SettingDivider()
    Choices("fit", FixedFit.entries, start.fit, {
        when (it) {
            FixedFit.PAGE -> "whole page"
            FixedFit.WIDTH -> "width"
            FixedFit.HEIGHT -> "height"
        }
    }) { fit -> change { it.copy(fit = fit) } }
    SettingDivider()
    if (start.continuous) {
        Choices("scroll direction", listOf(false, true), start.horizontal, {
            if (it) "horizontal" else "vertical"
        }) { horizontal ->
            change { it.copy(horizontal = horizontal) }
        }
    } else {
        PreferenceToggle(
            "page turn animations",
            start.animateScroll,
        ) { animate -> change { it.copy(animateScroll = animate) } }
    }
    PreferenceToggle("invert page colors", start.inverted) { invert -> change { it.copy(inverted = invert) } }
    if (format == BookFormat.CBZ) {
        val direction = preferences.fixedDefaults[format]?.rtl
        Choices("reading direction", listOf(null, false, true), direction, {
            when (it) {
                null -> "from comic"
                true -> "right to left"
                false -> "left to right"
            }
        }) { rtl -> change { it.copy(rtl = rtl) } }
    } else {
        PreferenceToggle("crop page margins", start.crop) { crop -> change { it.copy(crop = crop) } }
    }
    PreferenceToggle("sweep zoomed rows", start.lineSweep) { sweep -> change { it.copy(lineSweep = sweep) } }
    if (start.lineSweep) {
        Text("horizontal sweep")
        SavedIntervalSlider(true, start.sweepSeconds) { seconds -> change { it.copy(sweepSeconds = seconds) } }
    }
}

@Composable
private fun TxtOpeningChoices(
    options: TxtOptions,
    update: PreferenceUpdate,
) {
    SettingDivider()
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        TextButton({ expanded = true }) { Text("encoding · ${options.encoding ?: "automatic"}") }
        DropdownMenu(expanded, { expanded = false }) {
            for (encoding in listOf(null) + TxtOptions.encodings.filter(Charset::isSupported)) {
                DropdownMenuItem(
                    text = { Text(encoding ?: "automatic") },
                    onClick = {
                        expanded = false
                        update { it.copy(txtDefaults = it.txtDefaults.copy(encoding = encoding)) }
                    },
                )
            }
        }
    }
    PreferenceToggle("join wrapped lines", options.joinWrappedLines) { value ->
        update { it.copy(txtDefaults = it.txtDefaults.copy(joinWrappedLines = value)) }
    }
}

private const val FORMATS_PER_ROW = 3
