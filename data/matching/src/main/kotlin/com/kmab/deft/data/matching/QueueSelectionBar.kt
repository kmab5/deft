package com.kmab.deft.data.matching

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons

@Composable
internal fun QueueSelectionBar(
    count: Int,
    onClear: () -> Unit,
    onAll: () -> Unit,
    onRemove: () -> Unit,
    onLookup: () -> Unit,
    canLookup: Boolean,
) {
    val colors = LocalDeftColors.current
    Row(
        Modifier.fillMaxWidth().background(colors.surface2).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconButton(onClear) { Icon(DeftActionIcons.Close, "clear selection") }
        Text("$count selected", Modifier.weight(1f), style = DeftTypography.label)
        IconButton(onAll) { Icon(DeftActionIcons.Finished, "select all shown books") }
        IconButton(onLookup, enabled = canLookup) { Icon(DeftActionIcons.Match, "look up selected books") }
        IconButton(onRemove) { Icon(DeftActionIcons.Trash, "remove selected from queue", tint = colors.error) }
    }
}
