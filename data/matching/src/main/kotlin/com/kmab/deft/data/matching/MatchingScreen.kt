package com.kmab.deft.data.matching

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftNoticeKind
import com.kmab.deft.core.designsystem.DeftNoticeState
import com.kmab.deft.core.designsystem.DeftSettingsTopBar
import com.kmab.deft.core.designsystem.DeftShapes
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.FilterChip
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.LocalDeftNoticeState
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.IOException

@Composable
fun MatchingScreen(
    bookIds: List<Long>,
    onBack: () -> Unit,
    onBook: (Long) -> Unit,
) {
    val vm: MatchingViewModel = hiltViewModel()
    val repository = vm.repository
    val all by repository.books.collectAsState(initial = emptyList())
    val selection = remember(bookIds) { bookIds.toSet() }
    var remainingScope by remember { mutableStateOf(repository.unmatchedOnly) }
    val rows = remember(all, selection, remainingScope) { all.filter { it.inScope(selection, remainingScope) } }
    var consent by remember { mutableStateOf(repository.consented) }
    var filter by rememberSaveable(bookIds) { mutableStateOf<String?>(null) }
    val notices = LocalDeftNoticeState.current
    var job by remember { mutableStateOf<Job?>(null) }
    var activity by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf(0 to 0) }
    val scope = rememberCoroutineScope()
    val act: MatchAction = { label, block ->
        if (job == null) {
            activity = label
            progress = 0 to 0
            val next =
                scope.launch(start = CoroutineStart.LAZY) {
                    try {
                        matchingAction(notices, block)
                    } finally {
                        job = null
                    }
                }
            job = next
            next.start()
        }
    }
    val lookup: suspend (List<Long>) -> Unit = { ids ->
        val failure = repository.run(ids) { checked, total -> progress = checked to total }
        if (failure != null) notices?.show(failure, DeftNoticeKind.Error)
    }
    DisposableEffect(repository) { onDispose { job?.cancel() } }
    var prepared by rememberSaveable(bookIds) { mutableStateOf(false) }
    LaunchedEffect(bookIds) {
        if (!prepared) {
            repository.prepare(bookIds)
            prepared = true
        }
    }
    val colors = LocalDeftColors.current
    Scaffold(containerColor = colors.bg, contentColor = colors.text, topBar = {
        DeftSettingsTopBar("match edition", navigationIcon = {
            IconButton(onBack) { Icon(DeftActionIcons.Back, "back") }
        })
    }) { insets ->
        Column(Modifier.padding(insets)) {
            if (job != null) ActivityPanel(activity, progress, stop = { job?.cancel() })
            MatchingQueue(
                rows,
                bookIds.isEmpty(),
                filter,
                { filter = it },
                consent,
                job == null,
                repository,
                act,
                onBook,
                toggleProvider = {
                    job?.cancel()
                    repository.consent(it)
                    consent = it
                },
                resume = { act("looking up editions") { lookup(bookIds) } },
                catalog = { remaining ->
                    filter = null
                    act("looking up editions") {
                        val ids = repository.prepareCatalog(remaining)
                        remainingScope = remaining
                        if (ids.isEmpty()) notices?.show(emptyCatalogMessage(remaining)) else lookup(ids)
                    }
                },
                lookup = lookup,
            )
        }
    }
}

@Composable
private fun MatchingQueue(
    rows: List<MatchingBook>,
    library: Boolean,
    filter: String?,
    setFilter: (String?) -> Unit,
    consent: Boolean,
    idle: Boolean,
    repository: MatchingRepository,
    act: MatchAction,
    onBook: (Long) -> Unit,
    toggleProvider: (Boolean) -> Unit,
    resume: () -> Unit,
    catalog: (Boolean) -> Unit,
    lookup: suspend (List<Long>) -> Unit,
) {
    var marked by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    val markedIds = remember(marked) { marked.toSet() }
    val toggle: (Long) -> Unit = { id -> marked = if (id in markedIds) marked - id else marked + id }
    BackHandler(enabled = marked.isNotEmpty()) { marked = emptyList() }
    val visible = remember(rows, filter) { rows.filter { filter == null || it.entry.status == filter } }
    MatchingCovers {
        if (marked.isNotEmpty()) {
            QueueSelectionBar(
                count = marked.size,
                onClear = { marked = emptyList() },
                onAll = { marked = visible.map { it.entry.bookId } },
                onRemove = {
                    val ids = marked
                    act("updating queue") {
                        repository.removeFromQueue(ids)
                        marked = emptyList()
                    }
                },
                onLookup = {
                    val ids = marked
                    act("looking up editions") {
                        marked = emptyList()
                        repository.retrySelection(ids)
                        lookup(ids)
                    }
                },
                canLookup = consent,
            )
        }
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (marked.isEmpty()) {
                item { ProviderDisclosure(consent, toggleProvider) }
                item { QueueControls(rows, library, consent && idle, filter, setFilter, resume, catalog) }
            }
            items(visible, key = { it.entry.bookId }) { row ->
                val id = row.entry.bookId
                MatchingBookCard(
                    row,
                    repository,
                    consent,
                    idle,
                    act,
                    marked.isNotEmpty(),
                    id in markedIds,
                    openBook = { onBook(id) },
                    toggle = { toggle(id) },
                ) {
                    act("looking up editions") {
                        repository.recheck(id)
                        lookup(listOf(id))
                    }
                }
            }
        }
    }
}

private suspend fun matchingAction(
    notices: DeftNoticeState?,
    block: suspend () -> Unit,
) {
    try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: IOException) {
        notices?.show(lookupError(failure), DeftNoticeKind.Error)
    } catch (failure: IllegalStateException) {
        notices?.show(failure.localizedMessage ?: "The book changed. Try again.", DeftNoticeKind.Error)
    } catch (failure: IllegalArgumentException) {
        notices?.show(failure.localizedMessage ?: "Choose another edition.", DeftNoticeKind.Error)
    }
}

private fun emptyCatalogMessage(remaining: Boolean) =
    if (remaining) "No unmatched books in your library." else "Your library is empty."

internal typealias MatchAction = (String, suspend () -> Unit) -> Unit

@Composable
private fun ActivityPanel(
    label: String,
    progress: Pair<Int, Int>,
    stop: () -> Unit,
) {
    val colors = LocalDeftColors.current
    val (checked, total) = progress
    Column(Modifier.fillMaxWidth().background(colors.surface).padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = DeftTypography.title)
                if (total > 0) {
                    Text(
                        "$checked of $total checked",
                        style = DeftTypography.mono,
                        color = colors.dim,
                    )
                }
            }
            DeftButton("stop", stop, style = DeftButtonStyle.Secondary, icon = DeftActionIcons.Close)
        }
        if (total > 0) {
            LinearProgressIndicator(
                progress = { checked.toFloat() / total },
                modifier = Modifier.fillMaxWidth(),
                color = colors.accent,
                trackColor = colors.surface2,
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = colors.accent,
                trackColor = colors.surface2,
            )
        }
    }
}

@Composable
private fun QueueControls(
    rows: List<MatchingBook>,
    library: Boolean,
    enabled: Boolean,
    filter: String?,
    setFilter: (String?) -> Unit,
    resume: () -> Unit,
    catalog: (Boolean) -> Unit,
) {
    val pending = rows.count { it.entry.status == UNCHECKED || it.entry.status == FAILED }
    MatchPanel {
        MatchHeading(if (library) "library matching" else "selected books")
        if (rows.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(MATCHED, REVIEW, UNCHECKED, NONE, FAILED).forEach { status ->
                    val count = rows.count { it.entry.status == status }
                    if (count > 0 || status == filter) {
                        FilterChip("$count ${status.lowercase()}", filter == status, {
                            setFilter(
                                status.takeUnless {
                                    it ==
                                        filter
                                },
                            )
                        })
                    }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (pending > 0) {
                DeftButton(
                    if (rows.all { it.entry.status == UNCHECKED }) "look up editions" else "resume lookup",
                    resume,
                    enabled = enabled,
                    icon = DeftActionIcons.Match,
                )
            }
            if (library) {
                DeftButton("match remaining", { catalog(true) }, style = DeftButtonStyle.Secondary, enabled = enabled)
                DeftButton("match all books", { catalog(false) }, style = DeftButtonStyle.Secondary, enabled = enabled)
            }
        }
    }
}

@Composable
internal fun MatchPanel(content: @Composable ColumnScope.() -> Unit) {
    val colors = LocalDeftColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.surface, DeftShapes.card)
            .border(1.dp, colors.line, DeftShapes.card)
            .animateContentSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

@Composable
internal fun MatchHeading(text: String) {
    Text(text, style = DeftTypography.title, color = LocalDeftColors.current.text)
}

@Composable
private fun ProviderDisclosure(
    consent: Boolean,
    toggle: (Boolean) -> Unit,
) {
    var policies by rememberSaveable { mutableStateOf(false) }
    val colors = LocalDeftColors.current
    MatchPanel {
        MatchHeading("matching providers")
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(
                    consent,
                    role = Role.Checkbox,
                    onValueChange = toggle,
                ).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(DeftActionIcons.Match, null, Modifier.size(24.dp), tint = colors.accentText)
            Column(Modifier.weight(1f)) {
                Text("Open Library", style = DeftTypography.title)
                Text("ISBN or title and first author", style = DeftTypography.label, color = colors.dim)
            }
            Checkbox(consent, null)
        }
        HorizontalDivider(color = colors.line)
        Text(
            "Lookups send these details when you start a search. Cover previews send the cover ID.",
            style = DeftTypography.body,
        )
        DeftButton(
            "privacy & provider terms",
            { policies = true },
            style = DeftButtonStyle.Text,
            icon = DeftActionIcons.Info,
        )
    }
    if (policies) {
        val uri = LocalUriHandler.current
        val notices = LocalDeftNoticeState.current
        val open: (String) -> Unit = { url ->
            try {
                uri.openUri(url)
            } catch (_: IllegalArgumentException) {
                notices?.show("No browser available to open this link.", DeftNoticeKind.Error)
            }
        }
        AlertDialog(
            onDismissRequest = { policies = false },
            title = { Text("privacy & provider terms") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MatchHeading("Deft privacy")
                    Text("Your files, notes and reading history stay on this device.")
                    HorizontalDivider(color = colors.line)
                    MatchHeading("Open Library")
                    Text("The Internet Archive operates Open Library. Its policies apply to requests.")
                    DeftButton("provider terms", {
                        open("https://archive.org/about/terms")
                    }, style = DeftButtonStyle.Text, icon = DeftActionIcons.ExternalLink)
                    DeftButton("provider privacy", {
                        open("https://archive.org/about/terms#privacy")
                    }, style = DeftButtonStyle.Text, icon = DeftActionIcons.ExternalLink)
                }
            },
            confirmButton = { DeftButton("close", { policies = false }) },
        )
    }
}
