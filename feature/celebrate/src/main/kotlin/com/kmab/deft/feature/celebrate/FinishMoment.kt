package com.kmab.deft.feature.celebrate

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftTypography

data class FinishCover(
    val title: String,
    val author: String,
    val path: String?,
)

data class FinishMoment(
    val series: List<String> = emptyList(),
    val covers: List<FinishCover> = emptyList(),
    val goal: Int? = null,
    val streak: Int? = null,
    val records: List<String> = emptyList(),
) {
    val headline get() =
        when {
            series.isNotEmpty() -> "series finished."
            goal != null -> "goal reached."
            else -> "finished."
        }
    val subtitle get() = series.firstOrNull() ?: goal?.let { "$it books this year" }
    val details get() =
        buildList {
            series.forEach { add("series finished · $it") }
            goal?.let { add("goal reached · $it books this year") }
            streak?.let { add("$it days in a row") }
            records.forEach { add("personal best · $it") }
        }
}

@Composable
internal fun MilestoneArt(
    moment: FinishMoment,
    book: FinishCover,
    progress: Float,
    modifier: Modifier,
) {
    when {
        moment.covers.isNotEmpty() ->
            Box(modifier, contentAlignment = Alignment.Center) {
                moment.covers.forEachIndexed { index, cover ->
                    val spread = index - (moment.covers.size - 1) / 2f
                    CelebrationCover(
                        cover.title,
                        cover.author,
                        cover.path,
                        Modifier.fillMaxWidth().rotate(spread * FAN_ANGLE).graphicsLayer {
                            translationX = spread * 18.dp.toPx() * progress
                        },
                    )
                }
            }
        moment.goal != null ->
            Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxSize(),
                    color = Color.Black,
                    trackColor = Color.Black.copy(alpha = .15f),
                    strokeWidth = 5.dp,
                )
                Text(moment.goal.toString(), style = DeftTypography.statMedium, color = Color.Black)
            }
        else -> CelebrationCover(book.title, book.author, book.path, modifier)
    }
}

private const val FAN_ANGLE = 12f
