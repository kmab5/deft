package com.kmab.deft.feature.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftSettingsTopBar
import com.kmab.deft.core.designsystem.DeftShapes
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons

private const val LOADING = "Loading licenses…"
private const val UNREADABLE = "The packaged notices could not be read."

private val NoticeGroup.icon: ImageVector
    get() =
        when (this) {
            NoticeGroup.Fonts -> DeftActionIcons.Title
            NoticeGroup.Engines -> DeftActionIcons.Reading
            NoticeGroup.Libraries -> DeftActionIcons.Source
            NoticeGroup.Other -> DeftActionIcons.License
        }

@Composable
private fun NoticesScaffold(
    onBack: () -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    val colors = LocalDeftColors.current
    Scaffold(
        containerColor = colors.bg,
        contentColor = colors.text,
        topBar = {
            DeftSettingsTopBar("third-party licenses", navigationIcon = {
                IconButton(onBack) { Icon(DeftActionIcons.Back, "back", tint = colors.text) }
            })
        },
        content = content,
    )
}

/** Every packaged notice as a tile, grouped by what the component is. A null list is still loading. */
@Composable
internal fun NoticeList(
    entries: List<NoticeEntry>?,
    scroll: ScrollState,
    onBack: () -> Unit,
    onOpen: (NoticeEntry) -> Unit,
) {
    val groups = remember(entries) { groupedNotices(entries.orEmpty()) }
    NoticesScaffold(onBack) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            when {
                entries == null -> Text(LOADING, style = DeftTypography.body)
                groups.isEmpty() -> Text(UNREADABLE, style = DeftTypography.body)
                else -> groups.forEach { (group, notices) -> NoticeGroupPanel(group, notices, onOpen) }
            }
        }
    }
}

@Composable
private fun NoticeGroupPanel(
    group: NoticeGroup,
    notices: List<NoticeEntry>,
    onOpen: (NoticeEntry) -> Unit,
) {
    SettingsPanel(Modifier.testTag("notices-${group.name}")) {
        Text(group.heading, style = DeftTypography.title, modifier = Modifier.semantics { heading() })
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = noticeColumns(maxWidth.value, LocalDensity.current.fontScale)
            Column(verticalArrangement = Arrangement.spacedBy(TILE_GAP_DP.dp)) {
                notices.chunked(columns).forEach { row ->
                    // Tiles in one row share the height of the tallest, so wrapped names stay aligned.
                    Row(
                        Modifier.height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(TILE_GAP_DP.dp),
                    ) {
                        row.forEach { entry ->
                            NoticeTile(entry, group.icon, Modifier.weight(1f).fillMaxHeight()) { onOpen(entry) }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun NoticeTile(
    entry: NoticeEntry,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalDeftColors.current
    Row(
        modifier
            .heightIn(min = 56.dp)
            .clip(DeftShapes.small)
            .border(1.dp, colors.line2, DeftShapes.small)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = entry.description }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = colors.muted)
        // The tile's description already names the component and its license.
        Column(Modifier.weight(1f).clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry.title, style = DeftTypography.label, color = colors.text)
            entry.kind?.let { Text(it.label, style = DeftTypography.mono, color = colors.muted) }
        }
    }
}

/** One notice, drawn block by block so a long license never becomes a single oversized text. */
@Composable
internal fun NoticeDetail(
    entry: NoticeEntry,
    blocks: List<NoticeBlock>?,
    onBack: () -> Unit,
) {
    NoticesScaffold(onBack) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize().testTag("notice-text"),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { NoticeHeader(entry) }
            when {
                blocks == null -> item { Text(LOADING, style = DeftTypography.body) }
                blocks.isEmpty() -> item { Text(UNREADABLE, style = DeftTypography.body) }
                else -> items(blocks, contentType = { it::class }) { NoticeBlockView(it) }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun NoticeHeader(entry: NoticeEntry) {
    SettingsPanel {
        Text(entry.title, style = DeftTypography.headline, modifier = Modifier.semantics { heading() })
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NoticeChip(entry.group.heading, entry.group.heading, entry.group.icon)
            entry.kind?.let { NoticeChip(it.label, it.spoken) }
        }
    }
}

@Composable
private fun NoticeChip(
    label: String,
    spoken: String,
    icon: ImageVector? = null,
) {
    val colors = LocalDeftColors.current
    Row(
        Modifier
            .border(1.dp, colors.line2, DeftShapes.small)
            .clearAndSetSemantics { contentDescription = spoken }
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(16.dp), tint = colors.muted)
        Text(label, style = DeftTypography.mono, color = colors.muted)
    }
}

@Composable
private fun NoticeBlockView(block: NoticeBlock) {
    val colors = LocalDeftColors.current
    when (block) {
        is NoticeBlock.Heading ->
            Text(
                block.text,
                style = if (block.title) DeftTypography.title else DeftTypography.label,
                color = colors.text,
                modifier = Modifier.padding(top = 8.dp).semantics { heading() },
            )
        is NoticeBlock.Copyright ->
            Text(
                block.text,
                style = DeftTypography.mono,
                color = colors.muted,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .background(colors.surface2, DeftShapes.small)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        is NoticeBlock.Paragraph ->
            Text(
                block.text,
                style = DeftTypography.body,
                color = colors.text,
                modifier = Modifier.padding(start = if (block.indented) 16.dp else 0.dp),
            )
        is NoticeBlock.ListItem -> NoticeListItem(block)
        NoticeBlock.Rule -> HorizontalDivider(color = colors.line)
    }
}

@Composable
private fun NoticeListItem(item: NoticeBlock.ListItem) {
    val colors = LocalDeftColors.current
    Row(Modifier.padding(start = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Dashes and asterisks are one kind of bullet. Numbers and letters carry meaning and stay as written.
        val marker = if (item.marker in listOf("-", "*")) "•" else item.marker
        Text(marker, style = DeftTypography.body, color = colors.muted, modifier = Modifier.widthIn(min = 24.dp))
        Text(item.text, style = DeftTypography.body, color = colors.text, modifier = Modifier.weight(1f))
    }
}
