package com.kmab.deft.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kmab.deft.core.designsystem.DeftSettingsTopBar
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.core.model.TrackingPreferences

@Composable
internal fun GoalsSettingsScreen(
    onBack: () -> Unit,
    viewModel: TrackingSettingsViewModel = hiltViewModel(),
) {
    val preferences by viewModel.preferences.collectAsState()
    val error by viewModel.error.collectAsState()
    val colors = LocalDeftColors.current
    Scaffold(containerColor = colors.bg, contentColor = colors.text, topBar = {
        DeftSettingsTopBar("goals", navigationIcon = {
            IconButton(onBack) { Icon(DeftActionIcons.Back, "back") }
        })
    }) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GoalSetting(
                "yearly reading goal",
                "books",
                preferences.annualBookGoal,
                TrackingPreferences.BOOK_GOAL_RANGE,
                INITIAL_BOOK_GOAL,
            ) { target ->
                viewModel.update { it.copy(annualBookGoal = target) }
            }
            GoalSetting(
                "daily reading goal",
                "minutes",
                preferences.dailyMinutesGoal,
                TrackingPreferences.MINUTES_PER_DAY_RANGE,
                INITIAL_MINUTE_GOAL,
            ) { target ->
                viewModel.update { it.copy(dailyMinutesGoal = target) }
            }
            error?.let { Text(it, color = colors.error, style = DeftTypography.body) }
        }
    }
}

@Composable
private fun GoalSetting(
    title: String,
    unit: String,
    target: Int?,
    range: IntRange,
    initial: Int,
    save: (Int?) -> Unit,
) {
    PreferenceCard {
        var text by rememberSaveable(target) { mutableStateOf((target ?: initial).toString()) }
        SettingSwitch(title, target?.let { "$it $unit" } ?: "off", target != null) { enabled ->
            save(if (enabled) initial else null)
        }
        if (target != null) DurationField(title, unit, text, range, { text = it }, save)
    }
}

private const val INITIAL_BOOK_GOAL = 12
private const val INITIAL_MINUTE_GOAL = 20
