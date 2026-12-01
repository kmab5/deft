package com.kmab.deft.feature.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.semantics.Role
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
        containerColor = c.surface,
        contentColor = c.text,
    ) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Day statistics", Modifier.weight(1f), style = DeftTypography.headline)
                IconButton(onClick = close) { Icon(DeftActionIcons.Close, "Close day statistics") }
            }
            DayNavigation(day, today, choose)
            key(history, day) {
                val details by produceState<ReadingDay?>(null) {
                    value = withContext(Dispatchers.Default) { history.calendar(day, day)[day] ?: ReadingDay() }
                }
                details?.let { DayEntries(it) } ?: LoadingStats()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayNavigation(
    day: LocalDate,
    today: LocalDate,
    choose: (LocalDate) -> Unit,
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) {
        StatsDatePicker(day, end = maxOf(today, day), onDismiss = { picking = false }) {
            choose(it)
            picking = false
        }
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { picking = true }) {
            Text(day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)), style = DeftTypography.title)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { choose(today) }, enabled = day != today) { Text("Today") }
            IconButton(onClick = { choose(day.minusDays(1)) }, enabled = day > LocalDate.of(1, 1, 1)) {
                Icon(DeftActionIcons.ChevronRight, "Previous day", Modifier.rotate(BACKWARD_ROTATION))
            }
            IconButton(onClick = { choose(day.plusDays(1)) }, enabled = day < today) {
                Icon(DeftActionIcons.ChevronRight, "Next day")
            }
        }
    }
}

@Composable
private fun DayEntries(day: ReadingDay) {
    val c = LocalDeftColors.current
    LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text(
                dayTotals(day),
                Modifier.fillMaxWidth().background(c.surface2, RoundedCornerShape(10.dp)).padding(12.dp),
                style = DeftTypography.label,
                color = c.text,
            )
        }
        if (day.books.isEmpty()) item { Text("No reading recorded on this day.", style = DeftTypography.body) }
        items(day.books) { book ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (book.finishes > 0) FinishLabel(book) else Text(book.title, style = DeftTypography.title)
                Text(
                    "${duration(book.seconds)} read · ${pagesLabel(book.pages)}",
                    style = DeftTypography.body,
                    color = c.muted,
                )
            }
            HorizontalDivider(color = c.line)
        }
        if (day.hours.isNotEmpty()) {
            item {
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
