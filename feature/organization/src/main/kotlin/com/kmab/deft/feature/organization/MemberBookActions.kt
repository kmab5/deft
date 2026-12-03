package com.kmab.deft.feature.organization

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftShapes
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons

internal class MemberBookActions(
    val selectedIds: Set<Long>,
    private val toggle: (Long) -> Unit,
    private val open: (Long) -> Unit,
) {
    fun target(id: Long): Modifier =
        Modifier.semantics { selected = id in selectedIds }.combinedClickable(
            onLongClickLabel = "select book",
            onLongClick = { toggle(id) },
            onClick = { if (selectedIds.isEmpty()) open(id) else toggle(id) },
        )
}

@Composable
internal fun MemberBookSelection(
    ownerId: Long,
    bookIds: Set<Long>,
    onExport: (Set<Long>) -> Unit,
    onOpen: (Long) -> Unit,
    onRemove: ((Set<Long>) -> Unit)? = null,
    content: @Composable (MemberBookActions) -> Unit,
) {
    var chosen by rememberSaveable(ownerId) { mutableStateOf(emptyList<Long>()) }
    val selected = chosen.intersect(bookIds)
    LaunchedEffect(bookIds) { chosen = chosen.filter { it in bookIds } }
    val toggle: (Long) -> Unit = { id -> chosen = if (id in selected) chosen - id else chosen + id }
    BackHandler(selected.isNotEmpty()) { chosen = emptyList() }
    Column {
        AnimatedVisibility(selected.isNotEmpty()) {
            val colors = LocalDeftColors.current
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .background(colors.surface2, DeftShapes.card),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton({ chosen = emptyList() }) { Icon(DeftActionIcons.Close, "clear selection") }
                Text("${selected.size} selected", Modifier.weight(1f), style = DeftTypography.label)
                IconButton({ chosen = bookIds.toList() }) { Icon(DeftActionIcons.Finished, "select all books") }
                if (onRemove != null) {
                    IconButton({ onRemove(selected) }, enabled = selected.isNotEmpty()) {
                        Icon(DeftActionIcons.FolderMinus, "remove selected books from category", tint = colors.error)
                    }
                }
                IconButton({ if (selected.isNotEmpty()) onExport(selected) }) {
                    Icon(DeftActionIcons.Share, "export selected books", tint = colors.accentText)
                }
            }
        }
        content(MemberBookActions(selected, toggle, onOpen))
    }
}
