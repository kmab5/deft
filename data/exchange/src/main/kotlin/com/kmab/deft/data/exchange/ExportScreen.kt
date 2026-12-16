package com.kmab.deft.data.exchange

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftNoticeKind
import com.kmab.deft.core.designsystem.DeftSettingsTopBar
import com.kmab.deft.core.designsystem.DeftShapes
import com.kmab.deft.core.designsystem.DeftSwitch
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.FilterChip
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.LocalDeftNoticeState
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import kotlinx.coroutines.CancellationException

@Composable
fun ExportScreen(
    selectedBookIds: Set<Long>? = null,
    onBack: () -> Unit,
    onMatch: (Set<Long>) -> Unit,
    viewModel: ExportViewModel = hiltViewModel(),
) {
    var snapshot by remember(selectedBookIds) { mutableStateOf<ExportSnapshot?>(null) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val notices = LocalDeftNoticeState.current
    LaunchedEffect(selectedBookIds, retry) {
        failed = false
        try {
            snapshot = viewModel.repository.snapshot(selectedBookIds)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
            notices?.show("Couldn’t read the library for export.", DeftNoticeKind.Error)
        }
    }
    var format by rememberSaveable { mutableStateOf(ExportFormat.Profile) }
    var filter by rememberSaveable { mutableStateOf(ExportFilter.All) }
    var reviews by rememberSaveable { mutableStateOf(false) }
    var notes by rememberSaveable { mutableStateOf(false) }
    var quotes by rememberSaveable { mutableStateOf(false) }
    var categories by rememberSaveable { mutableStateOf(true) }
    var editionIds by rememberSaveable { mutableStateOf(true) }
    var locked by remember { mutableStateOf(false) }
    var unmatched by rememberSaveable { mutableStateOf(false) }
    val data = remember(snapshot, filter) { snapshot?.filtered(filter) }
    val matchedOnly = format != ExportFormat.Profile && !unmatched
    val eligible = remember(data, matchedOnly) { if (matchedOnly) data?.matchedOnly() else data }
    val grouping = rememberEditionGrouping(selectedBookIds)
    val groups = remember(eligible, grouping.groups) { grouping.visible(eligible?.byId.orEmpty().keys) }
    val preview = remember(eligible, groups) { eligible?.grouped(groups) }
    val missingMatch =
        remember(data) {
            data
                ?.books
                .orEmpty()
                .filter { !it.hasEditionIdentifier }
                .mapTo(mutableSetOf()) { it.id }
        }
    val privacy = ExportPrivacy(reviews, notes, quotes, categories, editionIds)
    val colors = LocalDeftColors.current
    Scaffold(containerColor = colors.bg, contentColor = colors.text, topBar = {
        DeftSettingsTopBar("export", navigationIcon = {
            IconButton(onBack) { Icon(DeftActionIcons.Back, "back", tint = colors.text) }
        })
    }) { padding ->
        Column(Modifier.padding(padding)) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (locked) {
                    Panel("export in progress", DeftActionIcons.Share) {
                        Body("Using the books and privacy options you selected.")
                    }
                } else if (data == null || eligible == null || preview == null) {
                    Panel("library preview", DeftActionIcons.List) {
                        if (failed) {
                            DeftButton("retry preview", { retry++ }, icon = DeftActionIcons.Refresh)
                        } else {
                            Body("Preparing books and reading history…")
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = colors.accent)
                        }
                    }
                } else {
                    FormatPanel(format) { format = it }
                    Panel(if (selectedBookIds == null) "library books" else "selected books", DeftActionIcons.List) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ExportFilter.entries.forEach {
                                FilterChip(it.label, filter == it, { filter = it })
                            }
                        }
                        if (format != ExportFormat.Profile) {
                            ExportMatchOptions(data.books.size, missingMatch, unmatched, { unmatched = it }, onMatch)
                        }
                    }
                    if (eligible.books.size >= 2) {
                        Panel("editions", DeftActionIcons.List) {
                            EditionGroupingPanel(eligible, grouping, groups)
                        }
                    }
                    ContentPanel(preview, format, unmatched, privacy) {
                        reviews = it.reviews
                        notes = it.notes
                        quotes = it.quotes
                        editionIds = it.editionIds
                        categories = it.categories
                    }
                }
            }
            ExportActions(preview, format, unmatched, privacy, preview?.books.orEmpty().size) { locked = it }
        }
    }
}

@Composable
private fun FormatPanel(
    format: ExportFormat,
    setFormat: (ExportFormat) -> Unit,
) {
    Panel("file format", DeftActionIcons.License) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ExportFormat.entries.forEach {
                FilterChip(it.label, format == it, { setFormat(it) })
            }
        }
        Body(
            when (format) {
                ExportFormat.Profile -> "A portable JSON profile of your reading history."
                ExportFormat.Goodreads -> "In Goodreads, choose Import books."
                ExportFormat.StoryGraph -> "Choose Import Goodreads in StoryGraph. Uses StoryGraph author names."
                ExportFormat.Hardcover -> "In Hardcover, choose Import → Hardcover CSV (custom CSV)."
            },
        )
    }
}

@Composable
private fun ContentPanel(
    data: ExportSnapshot,
    format: ExportFormat,
    unmatched: Boolean,
    privacy: ExportPrivacy,
    setPrivacy: (ExportPrivacy) -> Unit,
) {
    val isProfile = format == ExportFormat.Profile
    val included =
        remember(data, unmatched, isProfile) {
            data.books.filter { isProfile || unmatched || it.hasEditionIdentifier }
        }
    Panel("privacy & content", DeftActionIcons.Settings) {
        val reviewCount = remember(included) { included.count { !it.review.isNullOrBlank() } }
        Toggle("book reviews", "$reviewCount available", privacy.reviews) { setPrivacy(privacy.copy(reviews = it)) }
        if (isProfile) {
            Toggle("personal notes", "${data.noteCount} available", privacy.notes) {
                setPrivacy(privacy.copy(notes = it))
            }
            Toggle("quoted passages", "${data.quoteCount} available", privacy.quotes) {
                setPrivacy(privacy.copy(quotes = it))
            }
            Toggle("catalog identifiers", "Work, edition and serial identifiers, including ISBNs", privacy.editionIds) {
                setPrivacy(privacy.copy(editionIds = it))
            }
        }
        Toggle(
            if (isProfile) "categories" else "categories as tags",
            if (isProfile) "Names, memberships and category ratings" else "Use your category names as tags",
            privacy.categories,
        ) { setPrivacy(privacy.copy(categories = it)) }
    }
}

@Composable
private fun ExportMatchOptions(
    count: Int,
    remaining: Set<Long>,
    unmatched: Boolean,
    setUnmatched: (Boolean) -> Unit,
    onMatch: (Set<Long>) -> Unit,
) {
    Body("${count - remaining.size} of $count have an edition match.")
    if (remaining.isNotEmpty()) {
        DeftButton(
            "match remaining books (${remaining.size})",
            { onMatch(remaining) },
            style = DeftButtonStyle.Secondary,
            icon = DeftActionIcons.Match,
        )
        Toggle("include unmatched books", "Use the book’s own ISBN, title and author", unmatched, setUnmatched)
    }
}

@Composable
private fun Panel(
    title: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalDeftColors.current
    Surface(
        Modifier.fillMaxWidth(),
        shape = DeftShapes.card,
        color = colors.surface,
        contentColor = colors.text,
        border = BorderStroke(1.dp, colors.line),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, null, tint = colors.accentText)
                Text(title, style = DeftTypography.title)
            }
            content()
        }
    }
}

@Composable
private fun Body(text: String) = Text(text, color = LocalDeftColors.current.muted, style = DeftTypography.body)

@Composable
internal fun Toggle(
    label: String,
    detail: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = DeftTypography.label)
            Text(detail, color = LocalDeftColors.current.muted, style = DeftTypography.mono)
        }
        DeftSwitch(checked, null)
    }
}
