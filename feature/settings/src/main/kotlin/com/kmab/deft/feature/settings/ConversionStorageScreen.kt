package com.kmab.deft.feature.settings

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kmab.deft.core.datastore.ConversionPreferences
import com.kmab.deft.core.designsystem.DeftDialog
import com.kmab.deft.core.designsystem.DeftNoticeKind
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftNoticeState

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ConversionStorageScreen(
    back: () -> Unit,
    model: ConversionStorageViewModel = hiltViewModel(),
) {
    val prefs by model.preferences.collectAsState(initial = null)
    val size by model.size.collectAsState()
    val notices = LocalDeftNoticeState.current
    val context = LocalContext.current
    val reclaimable by model.reclaimable.collectAsState()
    var confirm by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(model) {
        model.refresh()
        model.errors.collect { notices?.show(it, DeftNoticeKind.Error) }
    }
    SettingsPage("storage", back) {
        prefs?.let { saved ->
            PreferenceCard {
                SettingSwitch(
                    "prepare books in background",
                    "Prepare text, FictionBook and Kindle books as they are added to your library.",
                    saved.prepareInBackground,
                ) { model.background(it) }
            }
            PreferenceCard {
                Text("prepared books", style = DeftTypography.title)
                Text("Cache limit", style = DeftTypography.label)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ConversionPreferences.limits.forEach { mib ->
                        val label = if (mib < MIB_PER_GIB) "$mib MiB" else "${mib / MIB_PER_GIB} GiB"
                        FilterChip(mib == saved.limitMiB, { model.limit(mib) }, label = { Text(label) })
                    }
                }
                size?.let { bytes -> Text("${Formatter.formatShortFileSize(context, bytes)} used") }
                Text("Cleared books are prepared again when opened. Reading history and notes are kept.")
                OutlinedButton(onClick = {
                    model.refresh()
                    confirm = true
                }, enabled = (size ?: 0L) > 0L) { Text("Clear cache") }
            }
        }
    }
    if (confirm) {
        val space = Formatter.formatShortFileSize(context, reclaimable)
        DeftDialog(
            "Clear prepared books?",
            "$space can be freed now. Open copies are removed when you close them. " +
                "Your sources, positions, bookmarks and notes are kept.",
            "Clear cache",
            {
                confirm = false
                model.clear()
            },
            { confirm = false },
        )
    }
}

private const val MIB_PER_GIB = 1024
