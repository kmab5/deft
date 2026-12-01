package com.kmab.deft.feature.stats

import android.animation.ValueAnimator
import android.content.ActivityNotFoundException
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import com.kmab.deft.core.model.YearReviewDetail
import com.kmab.deft.core.model.YearReviewMetric
import com.kmab.deft.core.model.YearReviewStyle
import com.kmab.deft.tracking.StatsBook
import com.kmab.deft.tracking.StatsHistory
import com.kmab.deft.tracking.YearReview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun YearReviewScreen(
    history: StatsHistory,
    preferences: TrackingPreferences,
    currentYear: Int,
    saveStyle: suspend (YearReviewStyle) -> Unit,
    onBack: () -> Unit,
) {
    var year by rememberSaveable { mutableIntStateOf(currentYear) }
    var style by remember { mutableStateOf(preferences.yearReviewStyle) }
    var options by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var pending by remember { mutableIntStateOf(0) }
    var saveError by remember { mutableStateOf(false) }
    LaunchedEffect(preferences.yearReviewStyle) {
        if (pending == 0) style = preferences.yearReviewStyle
    }
    val change: (YearReviewStyle) -> Unit = { updated ->
        style = updated
        pending++
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                saveStyle(updated)
                saveError = false
            } catch (_: IOException) {
                saveError = true
            } finally {
                pending--
            }
        }
    }
    Dialog(
        onDismissRequest = onBack,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val c = LocalDeftColors.current
        Surface(Modifier.fillMaxSize().testTag("year_review"), color = c.bg, contentColor = c.text) {
            key(history, year, preferences.streakMinutes) {
                val review by produceState<YearReview?>(null) {
                    value = withContext(Dispatchers.Default) { history.yearInReview(year, preferences.streakMinutes) }
                }
                var month by rememberSaveable { mutableIntStateOf(0) }
                if (month > 0) ReviewMonthDetails(YearMonth.of(year, month), history) { month = 0 }
                val content = review
                val layer = rememberGraphicsLayer()
                var capture by remember { mutableStateOf<CompletableDeferred<Unit>?>(null) }
                val context = LocalContext.current
                Column(Modifier.safeDrawingPadding()) {
                    ReviewToolbar(onBack, content?.hasReading() == true) {
                        val recorded = CompletableDeferred<Unit>()
                        capture = recorded
                        try {
                            recorded.await()
                            shareYearReview(context, layer, year)
                        } finally {
                            capture = null
                        }
                    }
                    if (saveError) {
                        Text(
                            "Couldn’t save review preferences.",
                            Modifier.padding(horizontal = 16.dp),
                            color = c.error,
                        )
                    }
                    YearSelector(year, currentYear, { options = true }) { year = it }
                    when {
                        content == null -> LoadingStats()
                        !content.hasReading() -> Box(Modifier.padding(16.dp)) { EmptyReview() }
                        else ->
                            ReviewDigest(
                                content,
                                year,
                                style,
                                preferences.celebrations,
                                layer,
                                capture,
                                feature = { change(style.copy(featured = it)) },
                                inspect = { month = it },
                            )
                    }
                }
            }
        }
        if (options) {
            YearReviewOptions(style, change) { options = false }
        }
    }
}

internal fun YearReview.hasReading(): Boolean =
    summary.activeSeconds > 0 || summary.finished > 0 || summary.pages > 0 || summary.longestStreak > 0 ||
        summary.abandonedRate != null

@Composable
private fun ReviewToolbar(
    onBack: () -> Unit,
    shareable: Boolean,
    share: suspend () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(DeftActionIcons.Back, "back to stats") }
        Text("Year in review", Modifier.weight(1f), style = DeftTypography.title)
        IconButton(
            onClick = {
                sharing = true
                error = null
                scope.launch {
                    try {
                        share()
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: IOException) {
                        error = "Couldn't create the review image."
                    } catch (_: IllegalStateException) {
                        error = "Couldn't capture the review image."
                    } catch (_: ActivityNotFoundException) {
                        error = "No app can share the review image."
                    } finally {
                        sharing = false
                    }
                }
            },
            enabled = shareable && !sharing,
        ) {
            if (sharing) {
                CircularProgressIndicator(Modifier.width(20.dp).height(20.dp), strokeWidth = 2.dp)
            } else {
                Icon(DeftActionIcons.Share, "Share year review as image")
            }
        }
    }
    error?.let { Text(it, Modifier.padding(horizontal = 16.dp), color = LocalDeftColors.current.error) }
}

@Composable
private fun YearSelector(
    year: Int,
    currentYear: Int,
    customize: () -> Unit,
    select: (Int) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { select(year - 1) }, enabled = year > 1) {
            Icon(DeftActionIcons.ChevronRight, "previous year", Modifier.rotate(BACKWARD_ROTATION))
        }
        Text(year.toString(), style = DeftTypography.headline)
        IconButton(onClick = { select(year + 1) }, enabled = year < currentYear) {
            Icon(DeftActionIcons.ChevronRight, "next year")
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            TextButton(
                onClick = customize,
                modifier =
                    Modifier.semantics {
                        contentDescription =
                            "Customize year in review"
                    },
            ) {
                Icon(DeftActionIcons.Settings, null)
                Text("Customize", Modifier.padding(start = 4.dp))
            }
        }
    }
}

@Composable
private fun EmptyReview() {
    StatsPanel {
        SectionTitle("No reading this year", DeftActionIcons.Reading)
        Text("Choose another year to see your reading history.", style = DeftTypography.body)
    }
}

@Composable
private fun ReviewDigest(
    review: YearReview,
    year: Int,
    style: YearReviewStyle,
    celebrate: Boolean,
    layer: GraphicsLayer,
    capture: CompletableDeferred<Unit>?,
    feature: (YearReviewMetric) -> Unit,
    inspect: (Int) -> Unit,
) {
    val c = LocalDeftColors.current
    val millis = if (celebrate && ValueAnimator.areAnimatorsEnabled()) DeftMotion.MEDIUM else 0
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier
                .animateContentSize(
                    tween(millis),
                ).widthIn(max = 1040.dp)
                .fillMaxWidth()
                .captureYearReview(layer) { capture?.complete(Unit) }
                .background(c.bg)
                .padding(if (style.compact) 8.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (style.compact) {
                CompactYearReview(review, year, style, feature)
            } else {
                val totals: @Composable () -> Unit = {
                    ReviewTotals(review, year, style, celebrate && capture == null, feature)
                }
                val calendar = YearReviewDetail.CALENDAR !in style.hiddenDetails
                val highlights: @Composable () -> Unit = {
                    if (style.books && bookDetails.any { it !in style.hiddenDetails }) ReviewBooks(review, style)
                    if (style.rhythm && rhythmDetails.any { it !in style.hiddenDetails }) ReviewRhythm(review, style)
                }
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (calendar && maxWidth >= 720.dp) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                totals()
                                highlights()
                            }
                            Box(Modifier.weight(1f)) { YearActivity(review, year, inspect) }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            totals()
                            if (calendar) YearActivity(review, year, inspect)
                            highlights()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewTotals(
    review: YearReview,
    year: Int,
    style: YearReviewStyle,
    animate: Boolean,
    feature: (YearReviewMetric) -> Unit,
) {
    val featured = style.highlighted ?: return
    val others = style.visibleMetrics.filterNot { it == featured }
    StatsPanel {
        Text("Deft  ·  $year", style = DeftTypography.mono, color = LocalDeftColors.current.accentText)
        SectionTitle("The reading year", DeftActionIcons.Reading)
        val metrics = listOf(featured) + others
        OverviewTiles(metrics.map { it.overviewMetric }, review.summary, animate) { tile ->
            feature(metrics.first { it.overviewMetric == tile })
        }
    }
}

@Composable
private fun ReviewBooks(
    review: YearReview,
    style: YearReviewStyle,
) {
    val books = review.topRatedBooks
    StatsPanel {
        SectionTitle("Books and authors", DeftActionIcons.Reading)
        if (YearReviewDetail.TOP_RATED !in style.hiddenDetails) {
            Text("Top rated", style = DeftTypography.label, color = LocalDeftColors.current.muted)
            if (books.isEmpty()) Text("No rated books", style = DeftTypography.body) else ReviewCovers(books)
        }
        if (YearReviewDetail.LONGEST_BOOK !in style.hiddenDetails) ReviewHighlight("Longest book", review.longestBook)
        if (YearReviewDetail.AUTHOR !in style.hiddenDetails) ReviewHighlight("Most-read author", review.mostReadAuthor)
    }
}

@Composable
private fun ReviewRhythm(
    review: YearReview,
    style: YearReviewStyle,
) {
    StatsPanel {
        SectionTitle("Reading rhythm", DeftActionIcons.History)
        if (YearReviewDetail.BUSIEST_MONTH !in style.hiddenDetails) {
            ReviewHighlight("Busiest month", review.busiestMonth?.getDisplayName(TextStyle.FULL, Locale.getDefault()))
        }
        if (YearReviewDetail.FAVORITE_HOUR !in style.hiddenDetails) {
            ReviewHighlight("Favorite time of day", review.favoriteHour?.let(::hourLabel))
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
        Text(value ?: "—", style = DeftTypography.headline, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ReviewCovers(books: List<StatsBook>) {
    val context = LocalContext.current.applicationContext
    val loader = remember(context) { ImageLoader.Builder(context).diskCache(null).build() }
    DisposableEffect(loader) { onDispose { loader.shutdown() } }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        books.forEach { book ->
            val file = remember(book.coverPath, context) { privateCoverFile(book.coverPath, context.filesDir) }
            val author = book.authors.joinToString()
            Column(Modifier.width(88.dp)) {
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
                Text(book.title, style = DeftTypography.cardTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
