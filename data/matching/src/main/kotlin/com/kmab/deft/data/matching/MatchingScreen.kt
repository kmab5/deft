package com.kmab.deft.data.matching

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kmab.deft.core.database.entity.EditionMatchEntity
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftSettingsTopBar
import com.kmab.deft.core.designsystem.DeftShapes
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONArray

@Composable
fun MatchingScreen(
    bookIds: List<Long>,
    onBack: () -> Unit,
) {
    val vm: MatchingViewModel = hiltViewModel()
    MatchingContent(vm.repository, bookIds, onBack)
}

@Composable
@Suppress("CyclomaticComplexMethod") // Consent, queue progress and review actions have independent UI states.
private fun MatchingContent(
    repository: MatchingRepository,
    bookIds: List<Long>,
    onBack: () -> Unit,
) {
    val all by repository.books.collectAsState(initial = emptyList())
    val selected = remember(bookIds) { bookIds.toSet() }
    val rows = remember(all, selected) { if (selected.isEmpty()) all else all.filter { it.entry.bookId in selected } }
    var consent by remember { mutableStateOf(repository.consented) }
    var job by remember { mutableStateOf<Job?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val act: (suspend () -> Unit) -> Unit = { block ->
        if (job == null) {
            val next =
                scope
                    .launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                        try {
                            block()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (failure: java.io.IOException) {
                            message = failure.localizedMessage ?: "This action could not finish. Please try again."
                        } catch (failure: IllegalStateException) {
                            message = failure.localizedMessage ?: "The book may have changed. Please try again."
                        } catch (failure: IllegalArgumentException) {
                            message = failure.localizedMessage ?: "Please choose another edition."
                        } finally {
                            job = null
                        }
                    }
            job = next
            next.start()
        }
    }
    DisposableEffect(repository) { onDispose { job?.cancel() } }
    LaunchedEffect(bookIds) { repository.prepare(bookIds) }
    val colors = LocalDeftColors.current
    Scaffold(containerColor = colors.bg, contentColor = colors.text, topBar = {
        Column {
            DeftSettingsTopBar("match edition", navigationIcon = {
                IconButton(onBack) { Icon(DeftActionIcons.Back, "back") }
            })
            if (job != null) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("lookup in progress", Modifier.weight(1f))
                    DeftButton("stop", { job?.cancel() }, style = DeftButtonStyle.Secondary)
                }
            }
        }
    }) { insets ->
        LazyColumn(
            modifier = Modifier.padding(insets).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                ProviderDisclosure(consent) {
                    if (job != null) job?.cancel()
                    repository.consent(!consent)
                    consent = repository.consented
                }
            }
            item {
                val unchecked = rows.count { it.entry.status == UNCHECKED }
                val reviews = rows.count { it.entry.status == REVIEW }
                val failed = rows.count { it.entry.status == FAILED }
                Text("${rows.count { it.match != null }} matched · $reviews pending review · $unchecked unchecked")
                if (failed > 0) Text("$failed failed. Check your connection and try again.")
                if (job == null && unchecked + failed > 0) {
                    DeftButton(
                        if (rows.any { it.entry.status != UNCHECKED }) "resume lookup" else "look up editions",
                        { act { message = repository.run(bookIds) } },
                        enabled = consent,
                    )
                } else if (rows.isEmpty()) {
                    Text("Choose match edition on a book, or select books in the library to match together.")
                }
                message?.let { Text(it) }
            }
            items(rows, key = { it.entry.bookId }) { row ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(colors.surface, DeftShapes.card)
                        .border(1.dp, colors.line, DeftShapes.card)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("your book", color = colors.dim, style = DeftTypography.label)
                    Text(row.local.title, style = DeftTypography.headline)
                    if (row.authors.isNotEmpty()) Text(row.authors.joinToString())
                    row.local.isbn?.let { Text("ISBN $it") }
                    Text(row.entry.status.lowercase())
                    row.match?.let { MatchedEdition(row, it, repository, consent, job == null, act) }
                    if (row.entry.status == REVIEW) {
                        val choices = remember(row.entry.candidates) { decodeCandidates(row.entry.candidates) }
                        choices.forEach { candidate ->
                            HorizontalDivider(color = colors.line)
                            EditionComparison(row, candidate)
                            candidate.cover?.let { cover ->
                                CoverPreview(repository, cover, consent, job == null, act)
                            }
                            Button(
                                onClick = { act { repository.confirm(row.entry.bookId, candidate.id) } },
                                enabled =
                                    job == null,
                            ) {
                                Text(if (row.match == null) "confirm edition" else "replace match")
                            }
                        }
                        TextButton(
                            onClick = { act { repository.skip(row.entry.bookId) } },
                            enabled = job == null,
                        ) { Text("no match") }
                    } else if (row.entry.status in setOf(MATCHED, NONE)) {
                        TextButton(
                            onClick = {
                                act {
                                    repository.recheck(row.entry.bookId)
                                    repository.run(listOf(row.entry.bookId))
                                }
                            },
                            enabled = consent && job == null,
                        ) { Text("look up again") }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditionComparison(
    row: MatchingBook,
    edition: Edition,
) {
    val colors = LocalDeftColors.current
    androidx.compose.foundation.layout.BoxWithConstraints {
        val wide = maxWidth >= 300.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale
        val local: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier) {
                Text("on this device", color = colors.dim, style = DeftTypography.label)
                Text(row.local.title)
                Text(row.authors.joinToString())
                row.local.isbn?.let { Text(it, style = DeftTypography.mono) }
            }
        }
        val remote: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier) {
                Text("Open Library edition", color = colors.accentText, style = DeftTypography.label)
                Text(edition.title)
                Text(edition.authors.joinToString())
                Text(
                    (listOfNotNull(edition.year) + edition.isbns + edition.id).joinToString(" · "),
                    style = DeftTypography.mono,
                )
            }
        }
        if (wide) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                local(Modifier.weight(1f))
                remote(Modifier.weight(1f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                local(Modifier)
                remote(Modifier)
            }
        }
    }
}

@Composable
private fun ProviderDisclosure(
    consent: Boolean,
    toggle: () -> Unit,
) {
    val uri = LocalUriHandler.current
    var privacy by remember { mutableStateOf(false) }
    Column {
        Text("Open Library", style = DeftTypography.headline)
        Text(
            "When you start a lookup, Deft sends an ISBN or the title and first author to Open Library. " +
                "Reading history, book files and notes stay on your device.",
        )
        FlowRow {
            TextButton(onClick = { uri.openUri("https://archive.org/about/terms") }) { Text("provider terms") }
            TextButton(
                onClick = { uri.openUri("https://archive.org/about/terms#privacy") },
            ) { Text("provider privacy") }
            TextButton(onClick = { privacy = true }) { Text("Deft privacy") }
        }
        TextButton(onClick = toggle) { Text(if (consent) "turn off lookups" else "allow Open Library lookups") }
    }
    if (privacy) {
        AlertDialog(
            onDismissRequest = { privacy = false },
            title = { Text("Deft privacy") },
            text = {
                Text(
                    "Deft stores your library and reading activity on this device. Open Library receives a search " +
                        "only when you start a lookup. Previewing a cover sends its cover identifier.",
                )
            },
            confirmButton = { TextButton(onClick = { privacy = false }) { Text("close") } },
        )
    }
}

@Composable
private fun MatchedEdition(
    row: MatchingBook,
    match: EditionMatchEntity,
    repository: MatchingRepository,
    consent: Boolean,
    idle: Boolean,
    act: (suspend () -> Unit) -> Unit,
) {
    var editing by remember(match) { mutableStateOf(false) }
    var title by remember(match) { mutableStateOf(false) }
    var authors by remember(match) { mutableStateOf(false) }
    val names = remember(match.canonicalAuthors) { JSONArray(match.canonicalAuthors).strings() }
    Text(
        listOfNotNull(
            match.canonicalTitle,
            match.year,
            match.isbn13 ?: match.isbn10,
            match.editionId,
        ).joinToString(" · "),
    )
    TextButton(onClick = { editing = !editing }) { Text("use matched metadata") }
    if (editing) {
        MetadataChoice("title", row.local.title, match.canonicalTitle, title) { title = it }
        if (names.isNotEmpty()) {
            MetadataChoice("authors", row.authors.joinToString(), names.joinToString(), authors) {
                authors =
                    it
            }
        }
        Button(
            onClick = {
                act {
                    repository.apply(row.entry.bookId, title, authors)
                    editing = false
                }
            },
            enabled = idle && (title || authors),
        ) { Text("apply selected fields") }
    }
    match.coverId?.let { cover ->
        CoverPreview(
            repository,
            cover,
            consent,
            idle,
            act,
        ) { bitmap -> repository.useCover(row.entry.bookId, cover, bitmap) }
    }
}

@Composable
private fun MetadataChoice(
    label: String,
    old: String,
    new: String,
    selected: Boolean,
    change: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(selected, change)
        Column {
            Text(label)
            Text("current · $old")
            Text("matched · $new")
        }
    }
}

@Composable
private fun CoverPreview(
    repository: MatchingRepository,
    cover: Long,
    consent: Boolean,
    idle: Boolean,
    act: (suspend () -> Unit) -> Unit,
    replace: (suspend (Bitmap) -> Unit)? = null,
) {
    var preview by remember(cover) { mutableStateOf<Bitmap?>(null) }
    var saved by remember(cover) { mutableStateOf(false) }
    val image = preview
    if (image == null) {
        TextButton(onClick = {
            act { preview = repository.preview(cover) }
        }, enabled = consent && idle) { Text("preview cover") }
    } else {
        Image(image.asImageBitmap(), "Open Library cover", Modifier.heightIn(max = 180.dp).fillMaxWidth())
        if (replace != null) {
            Button(onClick = {
                act {
                    replace(image)
                    saved = true
                }
            }, enabled = idle && !saved) {
                Text(if (saved) "cover updated" else "use this cover")
            }
        }
    }
}
