package com.kmab.deft.feature.stats

import android.animation.ValueAnimator
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.kmab.deft.core.designsystem.CoverImage
import com.kmab.deft.core.designsystem.DeftMotion
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.GeneratedCover
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.core.designsystem.privateCoverFile
import com.kmab.deft.core.model.TrackingPreferences
import com.kmab.deft.tracking.StatsBook
import com.kmab.deft.tracking.StatsHistory
import com.kmab.deft.tracking.YearReview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun YearReviewScreen(
    history: StatsHistory,
    preferences: TrackingPreferences,
    currentYear: Int,
    onBack: () -> Unit,
) {
    var year by rememberSaveable { mutableIntStateOf(currentYear) }
    val c = LocalDeftColors.current
    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(DeftActionIcons.Back, "back to stats") }
            Text("Year in review", Modifier.weight(1f), style = DeftTypography.title, color = c.text)
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = { year-- }, enabled = year > 1) {
                Icon(DeftActionIcons.ChevronRight, "previous year", Modifier.rotate(BACKWARD_ROTATION))
            }
            Text(year.toString(), style = DeftTypography.display, color = c.accentText)
            IconButton(
                onClick = { year++ },
                enabled = year < currentYear,
            ) { Icon(DeftActionIcons.ChevronRight, "next year") }
        }
        val review by produceState<YearReview?>(null, history, year, preferences.streakMinutes) {
            value = withContext(Dispatchers.Default) { history.yearInReview(year, preferences.streakMinutes) }
        }
        val motion = preferences.celebrations && ValueAnimator.areAnimatorsEnabled()
        val transitionMillis = if (motion) DeftMotion.MEDIUM else 0
        Crossfade(review, animationSpec = tween(transitionMillis), label = "Year in review") { current ->
            if (current != null) ReviewDigest(current) else LoadingStats()
        }
    }
}

private enum class ReviewScene(
    val caption: String,
) {
    TOTALS("The reading year"),
    BOOKS("Books and authors"),
    RHYTHM("Reading rhythm"),
}

@Composable
private fun ReviewDigest(review: YearReview) {
    val summary = review.summary
    if (summary.activeSeconds == 0L && summary.finished == 0 && summary.abandonedRate == null) {
        StatsPanel {
            SectionTitle("No reading this year", DeftActionIcons.Reading)
            Text(
                "Choose another year to see your reading history.",
                style = DeftTypography.body,
                color = LocalDeftColors.current.muted,
            )
        }
    } else {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PanelPair(
                { ReviewSceneCard(ReviewScene.TOTALS, review) },
                { ReviewSceneCard(ReviewScene.BOOKS, review) },
            )
            ReviewSceneCard(ReviewScene.RHYTHM, review)
        }
    }
}

@Composable
private fun ReviewSceneCard(
    scene: ReviewScene,
    review: YearReview,
) {
    val c = LocalDeftColors.current
    StatsPanel {
        when (scene) {
            ReviewScene.TOTALS -> {
                SectionTitle(scene.caption, DeftActionIcons.History)
                Text(duration(review.summary.activeSeconds), style = DeftTypography.celebrate, color = c.accentText)
                Text("time read", style = DeftTypography.title, color = c.muted)
                HorizontalDivider(color = c.line)
                ValueRow("Books finished", review.summary.finished.toString())
                ValueRow("Pages read", review.summary.pages.toString())
            }
            ReviewScene.BOOKS -> {
                SectionTitle(scene.caption, DeftActionIcons.Reading)
                if (review.topRatedBooks.isNotEmpty()) {
                    Text("Top rated", style = DeftTypography.label, color = c.muted)
                    ReviewCovers(review.topRatedBooks)
                }
                ReviewHighlight("Longest book", review.longestBook)
                ReviewHighlight("Most-read author", review.mostReadAuthor)
            }
            ReviewScene.RHYTHM -> {
                SectionTitle(scene.caption, DeftActionIcons.History)
                ReviewHighlight(
                    "Busiest month",
                    review.busiestMonth?.getDisplayName(TextStyle.FULL, Locale.getDefault()),
                )
                ReviewHighlight("Favorite time of day", review.favoriteHour?.let(::hourLabel))
                ValueRow("Longest streak", "${review.summary.longestStreak} days")
            }
        }
    }
}

@Composable
private fun ReviewHighlight(
    label: String,
    value: String?,
) {
    Column {
        Text(label, style = DeftTypography.label, color = LocalDeftColors.current.muted)
        Text(value ?: "—", style = DeftTypography.headline, color = LocalDeftColors.current.text)
    }
}

@Composable
private fun ReviewCovers(books: List<StatsBook>) {
    val context = LocalContext.current.applicationContext
    val loader = remember(context) { ImageLoader.Builder(context).diskCache(null).build() }
    DisposableEffect(loader) { onDispose { loader.shutdown() } }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(books, key = { it.id }) { book ->
            val file = remember(book.coverPath, context) { privateCoverFile(book.coverPath, context.filesDir) }
            val author = book.authors.joinToString()
            Column(Modifier.width(96.dp)) {
                CoverImage(book.title, author) {
                    GeneratedCover(book.title, author)
                    if (file != null) {
                        AsyncImage(
                            model = file,
                            contentDescription = null,
                            imageLoader = loader,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
                Text(book.title, style = DeftTypography.cardTitle)
            }
        }
    }
}
