package com.kmab.deft.feature.organization

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kmab.deft.core.database.entity.AuthorEntity
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftDialog
import com.kmab.deft.core.designsystem.DeftNoticeKind
import com.kmab.deft.core.designsystem.DeftSheet
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.LocalDeftNoticeState
import com.kmab.deft.core.designsystem.icons.DeftActionIcons

@Composable
fun BookAuthorLinks(
    bookId: Long,
    fallback: String,
    openAuthor: (Long) -> Unit,
) {
    val model: OrganizationViewModel = hiltViewModel()
    val state by model.state.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    val authors =
        remember(snapshot, bookId) {
            val byId = snapshot?.authors.orEmpty().associate { it.author.id to it.author }
            val book = snapshot?.books?.firstOrNull { it.book.id == bookId }
            book?.authorIds.orEmpty().mapIndexedNotNull { index, id ->
                byId[id]?.let { it.copy(name = book?.creditNames?.getOrNull(index) ?: it.name) }
            }
        }
    if (authors.isEmpty()) {
        BookAuthorText(fallback)
    } else {
        BookByline(authors, openAuthor)
    }
}

@Composable
fun BookAuthorText(names: String) {
    var expanded by rememberSaveable(names) { mutableStateOf(false) }
    var overflows by remember(names) { mutableStateOf(false) }
    Column {
        Text(
            names,
            style = DeftTypography.body,
            color = LocalDeftColors.current.muted,
            maxLines = if (expanded) Int.MAX_VALUE else 2,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
        )
        if (expanded || overflows) {
            DeftButton(
                if (expanded) "show fewer" else "show all authors",
                { expanded = !expanded },
                style = DeftButtonStyle.Text,
            )
        }
    }
}

@Composable
internal fun BookByline(
    authors: List<AuthorEntity>,
    openAuthor: (Long) -> Unit,
) {
    val colors = LocalDeftColors.current
    val lead = authors.first()
    val others = authors.size - 1
    var showAuthors by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.heightIn(min = 48.dp).clickable(role = Role.Button) {
            if (others == 0) openAuthor(lead.id) else showAuthors = true
        },
        verticalArrangement = Arrangement.Center,
    ) {
        Text(lead.name, style = DeftTypography.body, color = colors.accentText)
        if (others > 0) {
            Text(
                if (others == 1) "1 more author" else "$others more authors",
                style = DeftTypography.label,
                color = colors.muted,
            )
        }
    }
    if (showAuthors) {
        DeftSheet({ showAuthors = false }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("authors", Modifier.weight(1f), style = DeftTypography.headline)
                IconButton({ showAuthors = false }) { Icon(DeftActionIcons.Close, "close") }
            }
            LazyColumn {
                items(authors) { author ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) {
                            showAuthors = false
                            openAuthor(author.id)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(author.name, Modifier.weight(1f), style = DeftTypography.body)
                        Icon(DeftActionIcons.ChevronRight, null, tint = colors.muted)
                    }
                }
            }
        }
    }
}

@Composable
fun BookOrganizationPanels(
    bookId: Long,
    openCategory: (Long) -> Unit,
    openBook: (Long) -> Unit,
) {
    val model: OrganizationViewModel = hiltViewModel()
    val state by model.state.collectAsStateWithLifecycle()
    val snapshot = state.snapshot
    if (snapshot == null) {
        if (state.loadFailed) OrganizationPanel { Text("Couldn't load this book's categories.") }
        return
    }
    val error by model.error.collectAsStateWithLifecycle()
    val sheetActive by model.sheetActive.collectAsStateWithLifecycle()
    val notices = LocalDeftNoticeState.current
    LaunchedEffect(error, sheetActive) {
        if (!sheetActive) {
            error?.let {
                notices?.show(it, DeftNoticeKind.Error)
                model.error.value = null
            }
        }
    }
    val memberships =
        snapshot.categories.mapNotNull { category ->
            category.books.find { it.book.book.id == bookId }?.let { category to it }
        }
    val next = snapshot.nextInSeries(bookId)
    var picking by rememberSaveable { mutableStateOf(false) }
    var removingId by rememberSaveable { mutableStateOf<Long?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        OrganizationPanel {
            Text("categories", style = DeftTypography.title)
            if (memberships.isEmpty()) Text("No categories yet.", style = DeftTypography.body)
            memberships.forEach { (category, member) ->
                val name = category.category.name
                val position = if (category.isSeries) "#${positionLabel(member.membership.position)} · " else ""
                val types = category.types.joinToString(" · ") { it.name }.ifEmpty { "untyped" }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                        OrganizationRow(name, position + types) { openCategory(category.category.id) }
                    }
                    IconButton({ removingId = category.category.id }) {
                        Icon(DeftActionIcons.Close, "remove from $name")
                    }
                }
            }
            DeftButton("add to category", { picking = true }, style = DeftButtonStyle.Secondary)
        }
        if (next.isNotEmpty()) {
            OrganizationPanel {
                Text("next in series", style = DeftTypography.title)
                next.forEach { item ->
                    OrganizationRow(
                        item.book.book.displayTitle(),
                        "${item.categoryName} · #${positionLabel(item.position)}",
                    ) {
                        openBook(item.book.book.id)
                    }
                }
            }
        }
    }
    if (picking) CategoryMembershipPicker(setOf(bookId), { picking = false }, { picking = false })
    val removing = memberships.firstOrNull { it.first.category.id == removingId }?.first
    if (removing != null) {
        DeftDialog(
            "remove from category?",
            "Remove this book from ${removing.category.name}. " +
                "Its reading history will be kept.",
            "remove",
            {
                removingId = null
                model.edit { removeMember(removing.category.id, bookId) }
            },
            { removingId = null },
        )
    }
}
