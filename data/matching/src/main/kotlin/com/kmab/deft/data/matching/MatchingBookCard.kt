package com.kmab.deft.data.matching

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.kmab.deft.core.database.entity.EditionMatchEntity
import com.kmab.deft.core.designsystem.CoverImage
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftNoticeKind
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.GeneratedCover
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.LocalDeftNoticeState
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.core.designsystem.privateCoverFile
import org.json.JSONArray

@Composable
internal fun MatchingBookCard(
    row: MatchingBook,
    repository: MatchingRepository,
    consent: Boolean,
    idle: Boolean,
    act: MatchAction,
    selecting: Boolean,
    selected: Boolean,
    openBook: () -> Unit,
    toggle: () -> Unit,
    recheck: () -> Unit,
) {
    val colors = LocalDeftColors.current
    val notices = LocalDeftNoticeState.current
    MatchPanel {
        QueueIdentity(row, selecting, selected, idle, openBook, toggle)
        if (selecting) return@MatchPanel
        HorizontalDivider(color = colors.line)
        Text(row.entry.status.lowercase(), style = DeftTypography.label, color = colors.accentText)
        row.match?.let { match ->
            MatchHeading(match.canonicalTitle)
            Text(JSONArray(match.canonicalAuthors).strings().joinToString(), style = DeftTypography.body)
            EditionDetails(match.year, listOfNotNull(match.isbn13, match.isbn10), match.editionId)
            MetadataActions(row, match, idle, repository, act)
            match.coverId?.let { cover ->
                CoverPreview(cover, match.canonicalTitle, consent && idle, repository, act) { bitmap ->
                    repository.useCover(row.entry.bookId, cover, bitmap)
                    notices?.show("Edition cover applied.", DeftNoticeKind.Success)
                }
            }
        }
        if (row.entry.status == REVIEW) {
            ReviewChoices(row, idle, consent, repository, act)
        } else if (row.entry.status in setOf(MATCHED, NONE, FAILED)) {
            DeftButton(
                "look up again",
                recheck,
                style = DeftButtonStyle.Text,
                enabled = consent && idle,
                icon = DeftActionIcons.Refresh,
            )
        }
    }
}

@Composable
private fun QueueIdentity(
    row: MatchingBook,
    selecting: Boolean,
    selected: Boolean,
    idle: Boolean,
    openBook: () -> Unit,
    toggle: () -> Unit,
) {
    val colors = LocalDeftColors.current
    Row(
        Modifier.fillMaxWidth().combinedClickable(
            onClickLabel = if (selecting) "toggle selection" else "open book",
            onLongClickLabel = "select book",
            onLongClick = toggle.takeIf { idle },
            onClick = if (selecting) toggle else openBook,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OriginalCover(row)
        Column(Modifier.weight(1f)) {
            Text("your book", style = DeftTypography.label, color = colors.dim)
            Text(row.originalTitle.ifBlank { "<no-title>" }, style = DeftTypography.title)
            Text(row.originalAuthors.joinToString().ifBlank { "<no-author>" }, style = DeftTypography.body)
            row.local.isbn?.let { Text("ISBN $it", style = DeftTypography.mono, color = colors.dim) }
        }
        Checkbox(
            checked = selected,
            onCheckedChange = { toggle() },
            enabled = idle,
            modifier = Modifier.semantics { contentDescription = "select ${row.originalTitle}" },
        )
    }
}

@Composable
private fun OriginalCover(row: MatchingBook) {
    val context = LocalContext.current.applicationContext
    val cover = remember(row.originalCover, context) { privateCoverFile(row.originalCover, context.filesDir) }
    val author = row.originalAuthors.joinToString()
    val loader = LocalMatchCoverLoader.current
    CoverImage(row.originalTitle, author, Modifier.width(52.dp)) {
        GeneratedCover(row.originalTitle, author)
        if (cover != null && loader != null) {
            AsyncImage(cover, null, loader, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

internal val LocalMatchCoverLoader = androidx.compose.runtime.staticCompositionLocalOf<ImageLoader?> { null }

@Composable
internal fun MatchingCovers(content: @Composable () -> Unit) {
    val context = LocalContext.current.applicationContext
    val loader = remember(context) { ImageLoader.Builder(context).diskCache(null).build() }
    DisposableEffect(loader) { onDispose { loader.shutdown() } }
    androidx.compose.runtime.CompositionLocalProvider(LocalMatchCoverLoader provides loader, content = content)
}

@Composable
private fun EditionDetails(
    year: String?,
    isbns: List<String>,
    id: String,
) {
    val colors = LocalDeftColors.current
    listOfNotNull(
        year?.let {
            "published  $it"
        },
        isbns.joinToString(" · ").takeIf { it.isNotEmpty() }?.let { "ISBN  $it" },
        "edition  $id",
    ).forEach {
        Text(it, style = DeftTypography.mono, color = colors.dim)
    }
}

@Composable
private fun ReviewChoices(
    row: MatchingBook,
    idle: Boolean,
    consent: Boolean,
    repository: MatchingRepository,
    act: MatchAction,
) {
    val choices = remember(row.entry.candidates) { decodeCandidates(row.entry.candidates) }
    val suggestedId = remember(choices, row.local) { choices.suggested(row.local)?.id }
    var selectedId by rememberSaveable(row.entry.candidates) {
        mutableStateOf(suggestedId ?: choices.singleOrNull()?.id)
    }
    val colors = LocalDeftColors.current
    MatchHeading("choose an edition")
    choices.forEach { candidate ->
        val selected = selectedId == candidate.id
        Row(
            Modifier
                .fillMaxWidth()
                .selectable(selected, role = Role.RadioButton) { selectedId = candidate.id }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            RadioButton(selected, null)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (candidate.id == suggestedId) {
                    Text(
                        "suggested · same ISBN, title and author",
                        style = DeftTypography.label,
                        color = colors.accentText,
                    )
                }
                Text(candidate.title, style = DeftTypography.title)
                Text(candidate.authors.joinToString().ifBlank { "<no-author>" }, style = DeftTypography.body)
                if (selected) {
                    EditionDetails(candidate.year, candidate.isbns, candidate.id)
                } else {
                    val isbn = candidate.isbns.firstOrNull()?.let { "ISBN $it" }
                    Text(
                        listOfNotNull(candidate.year, isbn ?: candidate.id).joinToString(" · "),
                        style = DeftTypography.mono,
                        color = colors.dim,
                    )
                }
            }
        }
        if (selected) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DeftButton(
                    if (row.match == null) "confirm edition" else "replace match",
                    { act("saving edition") { repository.confirm(row.entry.bookId, candidate.id) } },
                    enabled = idle,
                    icon = DeftActionIcons.Check,
                )
                candidate.cover?.let { CoverPreview(it, candidate.title, consent && idle, repository, act) }
            }
        }
        HorizontalDivider(color = colors.line)
    }
    DeftButton(
        if (row.match == null) "no match" else "keep current match",
        { act("saving choice") { repository.skip(row.entry.bookId) } },
        style = DeftButtonStyle.Text,
        enabled = idle,
    )
}

@Composable
private fun MetadataActions(
    row: MatchingBook,
    match: EditionMatchEntity,
    idle: Boolean,
    repository: MatchingRepository,
    act: MatchAction,
) {
    var mode by rememberSaveable(match.editionId) { mutableStateOf<String?>(null) }
    val notices = LocalDeftNoticeState.current
    val names = remember(match.canonicalAuthors) { JSONArray(match.canonicalAuthors).strings() }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DeftButton("apply fields", {
            mode = "apply"
        }, style = DeftButtonStyle.Secondary, enabled = idle, icon = DeftActionIcons.Rename)
        if (row.titleOverridden || row.authorsOverridden || row.coverOverridden) {
            DeftButton("restore original", {
                mode = "restore"
            }, style = DeftButtonStyle.Text, enabled = idle, icon = DeftActionIcons.Return)
        }
    }
    mode?.let {
        val restore = it == "restore"
        FieldDialog(row, match, names, restore, idle, { mode = null }) { title, authors, cover ->
            act("saving fields") {
                if (restore) {
                    repository.restoreOriginal(row.entry.bookId, title, authors, cover)
                } else {
                    repository.apply(row.entry.bookId, title, authors)
                }
                mode = null
                notices?.show(
                    if (restore) "Original fields restored." else "Matched fields applied.",
                    DeftNoticeKind.Success,
                )
            }
        }
    }
}

@Composable
private fun FieldDialog(
    row: MatchingBook,
    match: EditionMatchEntity,
    names: List<String>,
    restore: Boolean,
    idle: Boolean,
    dismiss: () -> Unit,
    save: (Boolean, Boolean, Boolean) -> Unit,
) {
    var title by rememberSaveable(restore) { mutableStateOf(false) }
    var authors by rememberSaveable(restore) { mutableStateOf(false) }
    var cover by rememberSaveable(restore) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { dismiss() },
        title = { Text(if (restore) "restore original fields" else "apply matched fields") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!restore || row.titleOverridden) {
                    FieldChoice(
                        "title",
                        row.local.title,
                        if (restore) row.originalTitle else match.canonicalTitle,
                        title,
                    ) {
                        title =
                            it
                    }
                }
                if (if (restore) row.authorsOverridden else names.isNotEmpty()) {
                    FieldChoice(
                        "authors",
                        row.authors.joinToString(),
                        (if (restore) row.originalAuthors else names)
                            .joinToString()
                            .ifBlank {
                                "<no-author>"
                            },
                        authors,
                    ) {
                        authors =
                            it
                    }
                }
                if (restore &&
                    row.coverOverridden
                ) {
                    FieldChoice("cover", "custom cover", "original book cover", cover) {
                        cover =
                            it
                    }
                }
            }
        },
        confirmButton = {
            DeftButton(if (restore) "restore" else "apply", {
                save(title, authors, cover)
            }, enabled = idle && (title || authors || cover), icon = DeftActionIcons.Check)
        },
        dismissButton = { DeftButton("cancel", { dismiss() }, style = DeftButtonStyle.Text) },
    )
}

@Composable
private fun FieldChoice(
    label: String,
    current: String,
    proposed: String,
    selected: Boolean,
    change: (Boolean) -> Unit,
) {
    val colors = LocalDeftColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(
                selected,
                role = Role.Checkbox,
                onValueChange = change,
            ).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Checkbox(selected, null)
        Column {
            Text(label, style = DeftTypography.title)
            Text("current · $current", style = DeftTypography.label, color = colors.dim)
            Text("use · $proposed", style = DeftTypography.body)
        }
    }
}

@Composable
private fun CoverPreview(
    cover: Long,
    title: String,
    enabled: Boolean,
    repository: MatchingRepository,
    act: MatchAction,
    use: (suspend (Bitmap) -> Unit)? = null,
) {
    var preview by remember(cover) { mutableStateOf<Bitmap?>(null) }
    DeftButton("preview cover", {
        act("loading cover") { preview = repository.preview(cover) }
    }, style = DeftButtonStyle.Secondary, enabled = enabled)
    preview?.let { image ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text(title, style = DeftTypography.title) },
            text = {
                Image(
                    image.asImageBitmap(),
                    "Open Library cover",
                    Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    contentScale = ContentScale.Fit,
                )
            },
            confirmButton = {
                if (use == null) {
                    DeftButton("close", { preview = null })
                } else {
                    DeftButton("use this cover", {
                        act("saving cover") {
                            use(image)
                            preview = null
                        }
                    }, enabled = enabled, icon = DeftActionIcons.Check)
                }
            },
            dismissButton = { if (use != null) DeftButton("cancel", { preview = null }, style = DeftButtonStyle.Text) },
        )
    }
}
