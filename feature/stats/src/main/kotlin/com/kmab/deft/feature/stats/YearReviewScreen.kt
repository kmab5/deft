package com.kmab.deft.feature.stats

import android.animation.ValueAnimator
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.kmab.deft.core.designsystem.CoverImage
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.GeneratedCover
import com.kmab.deft.core.designsystem.LocalDeftColors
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
    Column(Modifier.fillMaxSize()) {
        TextButton(onClick = onBack) { Text("back to stats") }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            TextButton(onClick = { year-- }, enabled = year > 1) { Text("previous year") }
            Text(year.toString(), style = DeftTypography.statMedium)
            TextButton(onClick = { year++ }, enabled = year < currentYear) { Text("next year") }
        }
        key(history, year, preferences.streakMinutes) {
            val review by produceState<YearReview?>(null) {
                value = withContext(Dispatchers.Default) { history.yearInReview(year, preferences.streakMinutes) }
            }
            review?.let {
                val pages = remember(it) { reviewPages(it) }
                if (preferences.celebrations && ValueAnimator.areAnimatorsEnabled()) {
                    val state = rememberPagerState { pages.size }
                    Text(
                        "${state.currentPage + 1} / ${pages.size}",
                        Modifier.padding(horizontal = 16.dp),
                        style = DeftTypography.mono,
                    )
                    VerticalPager(state, modifier = Modifier.fillMaxSize()) { page ->
                        ReviewPage(pages[page], Modifier.fillMaxSize().verticalScroll(rememberScrollState()))
                    }
                } else {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        pages.forEach { page -> ReviewPage(page, Modifier.fillMaxWidth()) }
                    }
                }
            }
        }
    }
}

private data class ReviewPageData(
    val caption: String,
    val value: String,
    val books: List<StatsBook> = emptyList(),
)

private fun reviewPages(review: YearReview) =
    listOf(
        ReviewPageData("books finished", review.summary.finished.toString()),
        ReviewPageData("time read", duration(review.summary.activeSeconds)),
        ReviewPageData("pages read", review.summary.pages.toString()),
        ReviewPageData("top rated", review.topRatedBooks.firstOrNull()?.title ?: "—", review.topRatedBooks),
        ReviewPageData("longest book", review.longestBook ?: "—"),
        ReviewPageData("most-read author", review.mostReadAuthor ?: "—"),
        ReviewPageData(
            "busiest month",
            review.busiestMonth?.getDisplayName(TextStyle.FULL, Locale.getDefault()) ?: "—",
        ),
        ReviewPageData("favorite time of day", review.favoriteHour?.let(::hourLabel) ?: "—"),
    )

@Composable
private fun ReviewPage(
    page: ReviewPageData,
    modifier: Modifier,
) {
    val colors = LocalDeftColors.current
    Column(modifier.background(colors.surface).padding(20.dp), verticalArrangement = Arrangement.Center) {
        Text(page.caption, style = DeftTypography.title, color = colors.muted)
        Text(
            page.value,
            style = DeftTypography.statLarge.copy(fontSize = 56.sp, lineHeight = 62.sp),
            color = colors.text,
        )
        if (page.books.isNotEmpty()) ReviewCovers(page.books)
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
