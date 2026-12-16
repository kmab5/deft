package com.kmab.deft.feature.book

import android.text.Html
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.kmab.deft.core.database.entity.BookFileEntity
import com.kmab.deft.core.database.model.BookDetails
import com.kmab.deft.core.designsystem.CoverImage
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftShapes
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.GeneratedCover
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.PersonalBestStrip
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.core.designsystem.icons.DeftIcons
import com.kmab.deft.core.designsystem.privateCoverFile
import com.kmab.deft.feature.organization.BookAuthorLinks
import com.kmab.deft.feature.organization.BookAuthorText
import com.kmab.deft.feature.organization.BookOrganizationPanels
import kotlin.math.roundToInt

@Composable
internal fun BookDetailBody(
    details: BookDetails,
    modifier: Modifier,
    busy: Boolean,
    tracking: com.kmab.deft.core.model.BookTrackingSnapshot,
    actions: BookTrackingActions,
    organization: BookOrganizationLinks? = null,
    metrics: com.kmab.deft.tracking.BookStats?,
    personalRecord: List<String>,
    clearRecord: () -> Unit,
    preparing: Boolean,
    backgroundPreparation: Boolean,
    metadataActions: BookMetadataActions?,
    onRead: () -> Unit,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .testTag("book_detail")
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
                .animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            var displayedRecord by remember(details.book.id) { mutableStateOf(personalRecord) }
            LaunchedEffect(personalRecord) {
                if (personalRecord.isNotEmpty()) displayedRecord = personalRecord
            }
            AnimatedVisibility(personalRecord.isNotEmpty()) {
                PersonalBestStrip(displayedRecord, onDismiss = clearRecord)
            }
            BookIdentityPanel(details, busy, preparing, backgroundPreparation, organization?.openAuthor, onRead)
            if (organization != null && !details.book.ignored) {
                BookOrganizationPanels(details.book.id, organization.openCategory, organization.openBook)
            }
            BookTrackingCards(tracking, busy, actions)
            metrics?.let { BookStatistics(it) }
            BookDescription(details.book.description)
            BookEdition(details)
            metadataActions?.let { BookMetadataPanel(details, it, busy) }
            if (details.book.format == com.kmab.deft.core.model.BookFormat.TXT) TxtPreparationPanel(details)
            BookFiles(details.files)
        }
    }
}

@Composable
private fun BookIdentityPanel(
    details: BookDetails,
    busy: Boolean,
    preparing: Boolean,
    backgroundPreparation: Boolean,
    openAuthor: ((Long) -> Unit)?,
    onRead: () -> Unit,
) {
    val colors = LocalDeftColors.current
    val fontScale = LocalDensity.current.fontScale
    Surface(
        shape = DeftShapes.card,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.line),
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints(Modifier.padding(16.dp)) {
            val availableWidth = maxWidth
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (availableWidth < 280.dp || fontScale > STACKED_METADATA_FONT_SCALE) {
                    BookIdentity(details, openAuthor)
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        DetailCover(details, Modifier.width(80.dp))
                        Box(Modifier.weight(1f), contentAlignment = Alignment.BottomEnd) {
                            BookReadAction(details, busy, preparing, onRead)
                        }
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        DetailCover(details, Modifier.width(104.dp))
                        Column(
                            Modifier.weight(1f).heightIn(min = 156.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            BookIdentity(details, openAuthor)
                            Box(Modifier.align(Alignment.End).padding(top = 12.dp)) {
                                BookReadAction(details, busy, preparing, onRead)
                            }
                        }
                    }
                }
                SavedProgress(details)
                if (preparing || backgroundPreparation) PreparationStatus(preparing)
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun BookIdentity(
    details: BookDetails,
    openAuthor: ((Long) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = LocalDeftColors.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(details.displayTitle(), style = DeftTypography.headline, color = colors.text)
        if (openAuthor == null || details.book.ignored) {
            BookAuthorText(details.displayAuthors())
        } else {
            BookAuthorLinks(details.book.id, details.displayAuthors(), openAuthor)
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                details.book.format.displayName
                    .lowercase(),
                style = DeftTypography.mono,
                color = colors.muted,
            )
            if (details.book.ignored) BookStatus("ignored", DeftActionIcons.FolderMinus)
            if (details.book.drmProtected) BookStatus("protected", DeftIcons.Lock)
            if (details.files.none { !it.missing }) BookStatus("file missing", DeftActionIcons.Info)
        }
    }
}

@Composable
private fun BookStatus(
    label: String,
    icon: ImageVector,
) {
    val colors = LocalDeftColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(16.dp), tint = colors.muted)
        Text(label, style = DeftTypography.label, color = colors.muted)
    }
}

@Composable
private fun BookReadAction(
    details: BookDetails,
    busy: Boolean,
    preparing: Boolean,
    onRead: () -> Unit,
) {
    DeftButton(
        if (details.book.currentLocator == null) "read" else "continue",
        onRead,
        enabled = !busy && !preparing,
        icon = DeftIcons.Books,
    )
}

@Composable
private fun PreparationStatus(foreground: Boolean) {
    val colors = LocalDeftColors.current
    Surface(color = colors.surface2, shape = DeftShapes.small) {
        Column(
            Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column {
                Text(
                    if (foreground) "preparing your book" else "preparing in background",
                    style = DeftTypography.label,
                    color = colors.text,
                )
                if (foreground) {
                    Text("You can leave this page.", style = DeftTypography.body, color = colors.muted)
                }
            }
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = colors.accent,
                trackColor = colors.line2,
                gapSize = 0.dp,
            )
        }
    }
}

@Composable
private fun SavedProgress(details: BookDetails) {
    if (details.book.currentLocator == null) return
    val colors = LocalDeftColors.current
    val saved =
        details.book.totalProgression
            .coerceIn(0.0, 1.0)
            .toFloat()
    val progress by animateFloatAsState(saved, label = "saved book progress")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("saved position", style = DeftTypography.label, color = colors.muted)
            Text("${(saved * PERCENT_SCALE).roundToInt()}%", style = DeftTypography.mono, color = colors.text)
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth(),
            color = colors.accent,
            trackColor = colors.surface2,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
}

@Composable
private fun BookDescription(description: String?) {
    val plain =
        remember(description) {
            description?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }.orEmpty()
        }
    if (plain.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionTitle("about this book", DeftIcons.Books)
            val colors = LocalDeftColors.current
            Surface(
                modifier = Modifier.fillMaxWidth().testTag("book_description"),
                shape = DeftShapes.card,
                color = colors.surface,
                border = BorderStroke(1.dp, colors.line),
                shadowElevation = 2.dp,
            ) {
                Text(plain, Modifier.padding(16.dp), style = DeftTypography.body, color = colors.text)
            }
        }
    }
}

@Composable
private fun BookEdition(details: BookDetails) {
    val book = details.book
    val fields =
        listOf(
            "publisher" to book.publisher,
            "published" to book.publishedDate,
            "language" to book.language,
            "file ISBN-10" to book.isbn10,
            "file ISBN-13" to book.isbn13,
        ).filter { !it.second.isNullOrBlank() }
    EditionFields("edition", DeftActionIcons.Info, fields)
    details.matchedEdition?.let { match ->
        val authors =
            remember(match.canonicalAuthors) {
                val names = org.json.JSONArray(match.canonicalAuthors)
                (0 until names.length()).joinToString(", ") { names.getString(it) }
            }
        EditionFields(
            "matched edition",
            DeftActionIcons.Match,
            listOf(
                "provider" to "Open Library",
                "title" to match.canonicalTitle,
                "authors" to authors,
                "published" to match.year,
                "ISBN-10" to match.isbn10,
                "ISBN-13" to match.isbn13,
                "edition ID" to match.editionId,
                "work ID" to match.workId,
                "cover ID" to match.coverId?.toString(),
            ).filter { !it.second.isNullOrBlank() },
        )
    }
}

@Composable
private fun EditionFields(
    title: String,
    icon: ImageVector,
    fields: List<Pair<String, String?>>,
) {
    if (fields.isEmpty()) return
    val colors = LocalDeftColors.current
    DetailSection(title, icon) {
        fields.forEachIndexed { index, (label, value) ->
            if (index > 0) HorizontalDivider(color = colors.line)
            BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                if (
                    maxWidth < 280.dp ||
                    LocalDensity.current.fontScale > STACKED_METADATA_FONT_SCALE
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(label, style = DeftTypography.label, color = colors.muted)
                        Text(value.orEmpty(), style = DeftTypography.body, color = colors.text)
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(label, Modifier.width(88.dp), style = DeftTypography.body, color = colors.muted)
                        Text(value.orEmpty(), Modifier.weight(1f), style = DeftTypography.body, color = colors.text)
                    }
                }
            }
        }
    }
}

@Composable
private fun BookFiles(files: List<BookFileEntity>) {
    val colors = LocalDeftColors.current
    val context = LocalContext.current
    DetailSection(if (files.size == 1) "file" else "files", DeftActionIcons.Folder) {
        if (files.isEmpty()) {
            Text("No file is currently connected.", Modifier.padding(vertical = 12.dp), style = DeftTypography.body)
        }
        files.forEachIndexed { index, file ->
            if (index > 0) HorizontalDivider(color = colors.line)
            Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(file.displayPath, style = DeftTypography.body, color = colors.text)
                val summary =
                    listOfNotNull(
                        if (file.size >= 0) Formatter.formatShortFileSize(context, file.size) else null,
                        "missing".takeIf { file.missing },
                    ).joinToString(" · ")
                if (summary.isNotEmpty()) Text(summary, style = DeftTypography.mono, color = colors.muted)
            }
        }
    }
    Text("Your original files stay unchanged.", style = DeftTypography.body, color = colors.muted)
}

@Composable
internal fun DetailSection(
    title: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LocalDeftColors.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle(title, icon)
        Surface(
            shape = DeftShapes.card,
            color = colors.surface,
            border = BorderStroke(1.dp, colors.line),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(horizontal = 16.dp), content = content)
        }
    }
}

@Composable
private fun SectionTitle(
    title: String,
    icon: ImageVector,
) {
    val colors = LocalDeftColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp), tint = colors.muted)
        Text(title, style = DeftTypography.title, color = colors.text)
    }
}

@Composable
private fun DetailCover(
    details: BookDetails,
    modifier: Modifier,
) {
    val context = LocalContext.current.applicationContext
    val loader = remember(context) { ImageLoader.Builder(context).diskCache(null).build() }
    DisposableEffect(loader) { onDispose { loader.shutdown() } }
    val book = details.book
    val path = book.coverOverridePath ?: book.coverPath
    val cover = remember(path, context) { privateCoverFile(path, context.filesDir) }
    val density = LocalDensity.current
    CoverImage(details.displayTitle(), details.displayAuthors(), modifier.clearAndSetSemantics { }) {
        // This is decorative cover artwork. Accessible title/author labels above honor font scaling.
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1f)) {
            GeneratedCover(details.displayTitle(), details.displayAuthors())
        }
        if (cover != null) {
            AsyncImage(
                model = cover,
                contentDescription = null,
                imageLoader = loader,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

private fun BookDetails.displayTitle(): String = (book.titleOverride ?: book.title).trim().ifEmpty { "<no-title>" }

private fun BookDetails.displayAuthors(): String = authorsDisplay.trim().ifEmpty { "<no-author>" }

private const val PERCENT_SCALE = 100
private const val STACKED_METADATA_FONT_SCALE = 1.3f
