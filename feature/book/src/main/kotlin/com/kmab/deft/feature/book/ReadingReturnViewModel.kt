package com.kmab.deft.feature.book

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.kmab.deft.core.datastore.TrackingSettingsRepository
import com.kmab.deft.core.designsystem.DeftNoticeKind
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.LocalDeftNoticeState
import com.kmab.deft.tracking.StatsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import kotlin.math.cos
import kotlin.math.sin

@HiltViewModel
class ReadingReturnViewModel
    @Inject
    constructor(
        private val stats: StatsRepository,
        private val settings: TrackingSettingsRepository,
    ) : ViewModel() {
        internal suspend fun result(
            bookId: Long,
            since: Instant,
        ): Pair<SessionMilestones, Boolean> =
            withContext(Dispatchers.Default) {
                val history = stats.observe().first()
                val prefs = settings.preferences.first()
                if (history.sessions.none { it.bookId == bookId && it.startedAt >= since }) {
                    return@withContext SessionMilestones(null, emptyList()) to prefs.celebrations
                }
                val today = LocalDate.now()
                val prior = history.beforeVisit(bookId, since).summary(null, today, prefs.streakMinutes)
                val current = history.summary(null, today, prefs.streakMinutes)
                newMilestones(prior, current) to prefs.celebrations
            }
    }

@Composable
fun ReadingReturn(
    bookId: Long,
    startedAt: Instant,
    handled: () -> Unit,
    showRecord: (String) -> Unit,
    model: ReadingReturnViewModel = hiltViewModel(),
) {
    val notices = LocalDeftNoticeState.current
    var burst by rememberSaveable(bookId, startedAt.toEpochMilli()) { mutableStateOf<String?>(null) }
    var burstUntil by rememberSaveable(
        bookId,
        startedAt.toEpochMilli(),
    ) { androidx.compose.runtime.mutableLongStateOf(0L) }
    LaunchedEffect(bookId, startedAt) {
        if (burstUntil > 0L) {
            delay((burstUntil - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L))
            burst = null
            handled()
            return@LaunchedEffect
        }
        val (moment, enabled) =
            milestoneOr(
                SessionMilestones(null, emptyList()) to false,
            ) { model.result(bookId, startedAt) }
        val animate = enabled && android.animation.ValueAnimator.areAnimatorsEnabled()
        val streak = moment.streak
        when {
            streak != null -> {
                val label = "$streak days in a row"
                if (animate) {
                    burstUntil = android.os.SystemClock.elapsedRealtime() + BURST_MILLIS
                    burst = label
                    delay(BURST_MILLIS)
                    burst = null
                } else {
                    notices?.show(label, DeftNoticeKind.Success)
                }
            }
            animate && moment.records.isNotEmpty() -> showRecord(moment.records.joinToString(" · "))
        }
        handled()
    }
    AnimatedVisibility(burst != null) {
        val colors = LocalDeftColors.current
        Box(Modifier.fillMaxWidth().background(colors.accent).padding(16.dp), contentAlignment = Alignment.Center) {
            val progress = remember { Animatable(0f) }
            LaunchedEffect(Unit) { progress.animateTo(1f, tween(BURST_ANIMATION)) }
            Canvas(Modifier.matchParentSize()) {
                val radius = size.height * progress.value
                repeat(BURST_RAYS) { index ->
                    val angle = 2 * Math.PI * index / BURST_RAYS
                    val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                    drawLine(
                        colors.onAccent.copy(alpha = 1 - progress.value),
                        center + direction * radius,
                        center + direction * (radius + 8.dp.toPx()),
                        2.dp.toPx(),
                    )
                }
            }
            Text(burst.orEmpty(), style = DeftTypography.statMedium, color = colors.onAccent)
        }
    }
}

private const val BURST_MILLIS = 2600L

private const val BURST_RAYS = 16
private const val BURST_ANIMATION = 700
