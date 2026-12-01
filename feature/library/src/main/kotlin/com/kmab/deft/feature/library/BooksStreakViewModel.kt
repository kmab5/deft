package com.kmab.deft.feature.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kmab.deft.core.datastore.TrackingSettingsRepository
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.tracking.StatsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
internal class BooksStreakViewModel
    @Inject
    constructor(
        stats: StatsRepository,
        settings: TrackingSettingsRepository,
    ) : ViewModel() {
        private val dates =
            flow {
                while (true) {
                    emit(LocalDate.now())
                    delay(DATE_REFRESH_MILLIS)
                }
            }.distinctUntilChanged()
        val streak = stats.observeStreak(dates, settings.preferences.map { it.streakMinutes }.distinctUntilChanged())
    }

@Composable
internal fun BooksStreakBadge(model: BooksStreakViewModel = hiltViewModel()) {
    val reading by model.streak.collectAsStateWithLifecycle(initialValue = null)
    val streak = reading ?: return
    val c = LocalDeftColors.current
    val tint by animateColorAsState(if (streak.extendedToday) c.pausedText else c.muted, label = "streak earned today")
    Row(
        Modifier
            .background(if (streak.extendedToday) c.paused.copy(alpha = .15f) else c.surface2, CircleShape)
            .clearAndSetSemantics {
                contentDescription = "${streak.days}-day streak" + if (streak.extendedToday) ", extended today" else ""
            }.padding(horizontal = 9.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(DeftActionIcons.Streak, null, Modifier.size(16.dp), tint = tint)
        AnimatedContent(
            streak.days,
            label = "streak count",
        ) { Text(it.toString(), style = DeftTypography.label, color = tint) }
    }
}

private const val DATE_REFRESH_MILLIS = 60_000L
