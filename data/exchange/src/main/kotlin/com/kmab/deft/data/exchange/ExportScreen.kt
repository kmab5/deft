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
    val colors = LocalDeftColors.current
    Scaffold(containerColor = colors.bg, contentColor = colors.text, topBar = {
        DeftSettingsTopBar("export", navigationIcon = {
            IconButton(onBack) { Icon(DeftActionIcons.Back, "Back", tint = colors.text) }
        })
    }) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val data = snapshot
            when {
                data != null -> ExportOptions(data, selectedBookIds != null, onMatch)
                failed -> DeftButton("Retry preview", { retry++ }, icon = DeftActionIcons.Refresh)
                else -> Text("Preparing preview…", style = DeftTypography.body, color = colors.muted)
            }
        }
    }
}

@Composable
private fun ExportOptions(
    snapshot: ExportSnapshot,
    selected: Boolean,
    onMatch: (Set<Long>) -> Unit,
) {
    var csv by rememberSaveable { mutableStateOf(false) }
    var reviews by rememberSaveable { mutableStateOf(false) }
    var notes by rememberSaveable { mutableStateOf(false) }
    var quotes by rememberSaveable { mutableStateOf(false) }
    var unmatched by rememberSaveable { mutableStateOf(false) }
    val missingMatch =
        remember(snapshot) { snapshot.books.filter { it.edition == null }.mapTo(mutableSetOf()) { it.id } }
    val count = snapshot.books.size
    val bookCount = if (csv && !unmatched) count - missingMatch.size else count
    Panel("File format", DeftActionIcons.License) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip("Reading Profile", !csv, { csv = false })
            FilterChip("CSV", csv, { csv = true })
        }
        Body(
            if (csv) {
                "Import into Goodreads, StoryGraph or Hardcover."
            } else {
                "Books, ratings and reading history in JSON."
            },
        )
    }
    Panel("Include in export", DeftActionIcons.Settings) {
        Body(if (selected) "$count selected books" else "$count books in your library")
        if (csv) {
            Body("${count - missingMatch.size} of $count books have an edition match.")
            if (missingMatch.isNotEmpty()) {
                Toggle("Include ${missingMatch.size} unmatched by title and author", unmatched) { unmatched = it }
                Body("Importers may skip books without an ISBN.")
                DeftButton("Match remaining books", {
                    onMatch(missingMatch)
                }, style = DeftButtonStyle.Text, icon = DeftActionIcons.Match)
            }
        }
        Toggle("Reviews", reviews) { reviews = it }
        if (!csv) {
            Toggle("Personal notes", notes) { notes = it }
            Toggle("Quoted passages", quotes) { quotes = it }
        }
    }
    Panel("Preview", DeftActionIcons.List) {
        val marks = remember(snapshot) { snapshot.books.flatMap { it.marks } }
        Body(
            if (csv) {
                "$bookCount books to export"
            } else {
                "$count books · ${if (notes) marks.count { it.note != null } else 0} notes · " +
                    "${if (quotes) marks.count { it.quote != null } else 0} quoted passages"
            },
        )
        ExportActions(snapshot, csv, unmatched, ExportPrivacy(reviews, notes, quotes), bookCount > 0)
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
private fun Toggle(
    label: String,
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
        Text(label, Modifier.weight(1f), style = DeftTypography.label)
        DeftSwitch(checked, null)
    }
}
