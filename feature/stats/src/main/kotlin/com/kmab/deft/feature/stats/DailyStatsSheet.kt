package com.kmab.deft.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.tracking.DailyBook
import com.kmab.deft.tracking.ReadingDay
import com.kmab.deft.tracking.StatsHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun CalendarInfo(
    day: LocalDate,
    details: ReadingDay,
    open: () -> Unit,
) {
    val c = LocalDeftColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(c.surface2)
            .clickable(role = Role.Button, onClickLabel = "View day statistics", onClick = open)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(DeftActionIcons.Calendar, null, Modifier.size(18.dp), tint = c.accentText)
            Text(
                day.format(DateTimeFormatter.ofPattern("EEE, MMM d")),
                Modifier.weight(1f),
                style = DeftTypography.title,
            )
            Icon(DeftActionIcons.ChevronRight, "View day statistics", tint = c.muted)
        }
        Text(dayTotals(details), style = DeftTypography.body, color = c.muted)
        details.books.filter { it.finishes > 0 }.forEach { book ->
            FinishLabel(book)
        }
    }
}

@Composable
private fun FinishLabel(book: DailyBook) {
    val c = LocalDeftColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(DeftActionIcons.Finished, null, Modifier.size(16.dp), tint = c.finishedText)
        val repeat = if (book.finishes > 1) " ×${book.finishes}" else ""
        Text("Finished · ${book.title}$repeat", style = DeftTypography.label, color = c.finishedText)
    }
}

private fun pagesLabel(count: Int): String = if (count == 1) "1 page" else "$count pages"

private fun dayTotals(day: ReadingDay): String =
    listOf(
        "${duration(day.seconds)} read",
        if (day.sessions == 1) "1 session" else "${day.sessions} sessions",
        pagesLabel(day.pages),
    ).joinToString(" · ")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DailyStatsSheet(
    history: StatsHistory,
    day: LocalDate,
    today: LocalDate,
    choose: (LocalDate) -> Unit,
    close: () -> Unit,
) {
    val c = LocalDeftColors.current
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetMaxWidth = 840.dp,
        dragHandle = null,
        containerColor = c.surface,
        contentColor = c.text,
    ) {
        key(history, day) {
            val details by produceState<ReadingDay?>(null) {
                value = withContext(Dispatchers.Default) { history.calendar(day, day)[day] ?: ReadingDay() }
            }
            DailyStatsBody(day, today, details, choose, close)
        }
    }
}

@Composable
internal fun DailyStatsBody(
    day: LocalDate,
    today: LocalDate,
    details: ReadingDay?,
    choose: (LocalDate) -> Unit,
    close: () -> Unit,
) {
    val c = LocalDeftColors.current
    Column(Modifier.fillMaxWidth().testTag("day_statistics")) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Day statistics", Modifier.weight(1f).semantics { heading() }, style = DeftTypography.headline)
            TextButton(onClick = { choose(today) }, enabled = day != today) { Text("Today") }
            IconButton(onClick = close) { Icon(DeftActionIcons.Close, "Close day statistics", tint = c.muted) }
        }
        HorizontalDivider(color = c.line)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 600.dp && maxWidth > maxHeight) {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 14.dp)) {
                        item { DayNavigation(day, today, choose) }
                        item { Spacer(Modifier.height(12.dp)) }
                        item { details?.let { DayTotalsCard(it) } ?: LoadingStats() }
                    }
                    LazyColumn(Modifier.weight(BOOK_LIST_WEIGHT), contentPadding = PaddingValues(vertical = 14.dp)) {
                        dayEntries(details)
                    }
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp)) {
                    item { DayNavigation(day, today, choose) }
                    item { Spacer(Modifier.height(12.dp)) }
                    item { details?.let { DayTotalsCard(it) } ?: LoadingStats() }
                    item { Spacer(Modifier.height(20.dp)) }
                    dayEntries(details)
                }
            }
        }
    }
}

@Composable
private fun DayNavigation(
    day: LocalDate,
    today: LocalDate,
    choose: (LocalDate) -> Unit,
) {
    val c = LocalDeftColors.current
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) {
        StatsDatePicker(day, end = maxOf(today, day), onDismiss = { picking = false }) {
            choose(it)
            picking = false
        }
    }
    Row(
        Modifier.fillMaxWidth().background(c.surface2, RoundedCornerShape(12.dp)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { choose(day.minusDays(1)) }, enabled = day > LocalDate.of(1, 1, 1)) {
            Icon(DeftActionIcons.ChevronRight, "Previous day", Modifier.rotate(BACKWARD_ROTATION))
        }
        TextButton(onClick = { picking = true }, modifier = Modifier.weight(1f)) {
            Icon(DeftActionIcons.Calendar, null, Modifier.size(16.dp), tint = c.accentText)
            Text(
                day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)),
                Modifier.padding(start = 6.dp),
                style = DeftTypography.title,
                color = c.text,
            )
        }
        IconButton(onClick = { choose(day.plusDays(1)) }, enabled = day < today) {
            Icon(DeftActionIcons.ChevronRight, "Next day")
        }
    }
}

@Composable
private fun DayTotalsCard(day: ReadingDay) {
    val c = LocalDeftColors.current
    Column(
        Modifier.fillMaxWidth().background(c.accent.copy(alpha = .09f), RoundedCornerShape(12.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Time read", style = DeftTypography.label, color = c.text)
        Text(duration(day.seconds), style = DeftTypography.display, color = c.accentText)
        HorizontalDivider(color = c.accentText.copy(alpha = .22f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DayCounter("Sessions", day.sessions, Modifier.weight(1f))
            DayCounter("Pages read", day.pages, Modifier.weight(1f))
        }
    }
}

@Composable
private fun DayCounter(
    label: String,
    count: Int,
    modifier: Modifier,
) {
    val c = LocalDeftColors.current
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(count.toString(), style = DeftTypography.statMedium, color = c.text)
        Text(label, style = DeftTypography.label, color = c.muted)
    }
}

private fun LazyListScope.dayEntries(day: ReadingDay?) {
    if (day == null) return
    if (day.books.isEmpty()) {
        item {
            Text("No reading recorded on this day.", style = DeftTypography.body, color = LocalDeftColors.current.muted)
        }
        return
    }
    item { SectionTitle("Books read", DeftActionIcons.Reading) }
    itemsIndexed(day.books) { index, book ->
        DayBookRow(book)
        if (index < day.books.lastIndex) HorizontalDivider(color = LocalDeftColors.current.line)
    }
    if (day.hours.isNotEmpty()) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(Modifier.height(8.dp))
                SectionTitle("Time of day", DeftActionIcons.History)
                BarChart(
                    "Time of day",
                    day.hours.toSortedMap().map { (hour, seconds) ->
                        ChartBar(hourLabel(hour), seconds, duration(seconds))
                    },
                )
            }
        }
    }
}

@Composable
private fun DayBookRow(book: DailyBook) {
    val c = LocalDeftColors.current
    Column(
        Modifier.fillMaxWidth().padding(vertical = 12.dp).semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(book.title, style = DeftTypography.title, color = c.text)
        Text("${duration(book.seconds)} read · ${pagesLabel(book.pages)}", style = DeftTypography.body, color = c.muted)
        if (book.finishes > 0) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(DeftActionIcons.Finished, null, Modifier.size(14.dp), tint = c.finishedText)
                val label = if (book.finishes == 1) "Finished" else "Finished ×${book.finishes}"
                Text(label, style = DeftTypography.label, color = c.finishedText)
            }
        }
    }
}

private const val BOOK_LIST_WEIGHT = 1.25f
