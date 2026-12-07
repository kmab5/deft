package com.kmab.deft.data.exchange

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftSheet
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons

internal class EditionGrouping(
    groups: List<EditionGroup>? = null,
) {
    var groups by mutableStateOf(groups)

    fun visible(ids: Set<Long>) =
        groups.orEmpty().mapNotNull { group ->
            val members = group.members.intersect(ids)
            if (members.size < 2) return@mapNotNull null
            val representative = group.representative.takeIf { it in members } ?: members.first()
            EditionGroup(representative, members)
        }

    fun edit(
        visible: Set<Long>,
        current: EditionGroup?,
        replacement: EditionGroup?,
    ) {
        val result = mutableListOf<EditionGroup>()
        var members = replacement?.members.orEmpty()
        for (stored in groups.orEmpty()) {
            val editing = current != null && current.representative in stored.members
            val remaining = if (editing) stored.members - visible else stored.members - replacement?.members.orEmpty()
            if (editing && replacement != null) {
                members = members + remaining
            } else if (remaining.size >= 2) {
                val representative = stored.representative.takeIf { it in remaining } ?: remaining.first()
                result += EditionGroup(representative, remaining)
            }
        }
        if (replacement != null) result += replacement.copy(members = members)
        groups = result
    }
}

private val groupingSaver =
    listSaver<EditionGrouping, LongArray>(
        save = { state ->
            // An empty first array distinguishes an enabled export with no groups from disabled grouping.
            state.groups
                ?.let { groups ->
                    listOf(longArrayOf()) + groups.map { longArrayOf(it.representative) + it.members.toLongArray() }
                }.orEmpty()
        },
        restore = { rows ->
            EditionGrouping(
                rows.takeIf { it.isNotEmpty() }?.drop(1)?.map { EditionGroup(it.first(), it.drop(1).toSet()) },
            )
        },
    )

@Composable
internal fun rememberEditionGrouping(selectedBookIds: Set<Long>?): EditionGrouping =
    rememberSaveable(selectedBookIds, saver = groupingSaver) { EditionGrouping() }

@Composable
internal fun EditionGroupingPanel(
    snapshot: ExportSnapshot,
    grouping: EditionGrouping,
    groups: List<EditionGroup>,
) {
    val enabled = grouping.groups != null
    var reviewing by rememberSaveable { mutableStateOf(false) }
    // Zero denotes a new group. Stored book IDs are strictly positive.
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    Toggle("group similar editions", "Combine reading histories for this export.", enabled) { selected ->
        grouping.groups = if (selected) suggestEditionGroups(snapshot.books) else null
        reviewing = selected
    }
    if (!enabled) return
    val editions = groups.sumOf { it.members.size }
    Text("$editions editions in ${groups.size} groups", style = DeftTypography.body)
    DeftButton("review groups", { reviewing = true }, style = DeftButtonStyle.Secondary)
    val current = groups.find { it.representative == editing }
    if (editing != null) {
        val taken = remember(groups, current) { groups.filterNot { it == current }.flatMap { it.members }.toSet() }
        val available = remember(snapshot, taken) { snapshot.books.filterNot { it.id in taken }.sortedBy { it.title } }
        GroupEditor(available, current, { editing = null }) { replacement ->
            grouping.edit(snapshot.byId.keys, current, replacement)
            editing = null
        }
    } else if (reviewing) {
        DeftSheet({ reviewing = false }) {
            SheetHeading("edition groups") { reviewing = false }
            Text(
                "Each group exports one book. Its representative supplies the title, rating and review.",
                style = DeftTypography.body,
            )
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(groups, key = { it.representative }) { group ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(snapshot.byId.getValue(group.representative).title, style = DeftTypography.title)
                            Text("${group.members.size} editions", style = DeftTypography.label)
                        }
                        DeftButton("edit", { editing = group.representative }, style = DeftButtonStyle.Text)
                    }
                }
            }
            DeftButton(
                "create group",
                { editing = 0L },
                enabled = snapshot.books.size - editions >= 2,
                style = DeftButtonStyle.Secondary,
            )
        }
    }
}

@Composable
private fun GroupEditor(
    available: List<ExportBook>,
    group: EditionGroup?,
    cancel: () -> Unit,
    save: (EditionGroup?) -> Unit,
) {
    var chosen by rememberSaveable(group?.representative) {
        mutableStateOf(group?.members?.toLongArray() ?: longArrayOf())
    }
    val members = remember(chosen) { chosen.toSet() }
    var representative by rememberSaveable(group?.representative) { mutableStateOf(group?.representative) }
    var query by rememberSaveable { mutableStateOf("") }
    val results =
        remember(available, query) {
            available.filter {
                it.title.contains(query, true) ||
                    it.authors.any { author -> author.contains(query, true) }
            }
        }
    DeftSheet(cancel) {
        SheetHeading(if (group == null) "create group" else "edit group", cancel)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("find an edition") },
            singleLine = true,
        )
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(results, key = { it.id }) { book ->
                val checked = book.id in members
                Column {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox) {
                            val next = if (it) members + book.id else members - book.id
                            chosen = next.toLongArray()
                            if (representative !in next) representative = next.firstOrNull()
                        },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(checked, null)
                        Column {
                            Text(book.title, style = DeftTypography.body)
                            val details =
                                book.authors + listOfNotNull(book.format, book.year, book.hash.take(HASH_LENGTH))
                            Text(
                                details.joinToString(" · "),
                                style = DeftTypography.mono,
                                color = LocalDeftColors.current.muted,
                            )
                        }
                    }
                    if (checked) {
                        if (representative == book.id) {
                            Text(
                                "representative",
                                style = DeftTypography.label,
                                color = LocalDeftColors.current.accentText,
                            )
                        } else {
                            DeftButton(
                                "use as representative",
                                { representative = book.id },
                                style = DeftButtonStyle.Text,
                            )
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeftButton(
                "save group",
                { representative?.let { save(EditionGroup(it, members)) } },
                enabled = members.size >= 2,
            )
            if (group != null) DeftButton("ungroup", { save(null) }, style = DeftButtonStyle.Text)
        }
    }
}

private const val HASH_LENGTH = 8

@Composable
private fun SheetHeading(
    title: String,
    close: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = DeftTypography.headline)
        IconButton(close) { Icon(DeftActionIcons.Close, "close") }
    }
}
