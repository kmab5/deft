package com.kmab.deft.feature.organization

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.DeftDialog
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.core.model.CategoryOrder
import com.kmab.deft.library.organization.CategorySummary
import com.kmab.deft.library.organization.OrganizationSnapshot

@Composable
internal fun CategoryDetail(
    category: CategorySummary,
    snapshot: OrganizationSnapshot,
    model: OrganizationViewModel,
    close: () -> Unit,
    onExport: (Set<Long>) -> Unit = {},
    openBook: (Long) -> Unit,
) {
    val details = category.category
    var action by rememberSaveable(details.id) { mutableStateOf<String?>(null) }
    val closeSheet = { action = null }
    var grid by rememberSaveable(details.id) { mutableStateOf(false) }
    val availableWidth = LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale
    val columns = if (availableWidth < MEMBER_GRID_MIN_WIDTH) 1 else 2
    var removing by rememberSaveable(details.id) { mutableStateOf(emptyList<Long>()) }
    MemberBookSelection(
        details.id,
        category.books.map { it.book.book.id }.toSet(),
        onExport,
        openBook,
        onRemove = { removing = it.toList() },
    ) { selection ->
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                CategoryOverview(category) { action = it }
            }
            if (category.needsReview) item { CategoryReview(category, model) }
            item {
                CategoryBooksHeader(category, grid, { grid = it }, { action = it })
            }
            categoryMemberItems(category, model, grid, columns, selection)
        }
    }
    ConfirmRemoveMembers(removing, { removing = emptyList() }) { ids ->
        model.edit { removeMembers(details.id, ids) }
    }
    when (action) {
        "edit" -> CategoryEditor(category, snapshot.types, model, closeSheet)
        "rating" -> CategoryRatingSheet(category, model, closeSheet)
        "add" -> CategoryAddBooks(category, snapshot.books, model, closeSheet)
        "order" -> CategoryOrderSheet(category, model, closeSheet)
        "reorder" -> CategoryReorderSheet(category, model, closeSheet)
        "merge" -> CategoryMergeSheet(category, snapshot.categories, model, closeSheet, close)
        "delete" ->
            DeftDialog(
                "delete category?",
                if (details.autoCreated) {
                    "Books and reading history will be kept. " +
                        "Series auto-fill may recreate this category on a future scan."
                } else {
                    "Books and reading history will be kept."
                },
                "delete category",
                {
                    action = null
                    model.edit(close) {
                        deleteCategory(details.id)
                        model.covers.remove(details.coverPath)
                    }
                },
                closeSheet,
            )
    }
}

@Composable
private fun ConfirmRemoveMembers(
    removing: List<Long>,
    close: () -> Unit,
    remove: (Set<Long>) -> Unit,
) {
    if (removing.isEmpty()) return
    val label = if (removing.size == 1) "1 book" else "${removing.size} books"
    DeftDialog(
        "remove $label from this category?",
        "Your library, reading history and other categories will be kept.",
        "remove",
        {
            close()
            remove(removing.toSet())
        },
        close,
    )
}

@Composable
private fun CategoryBooksHeader(
    category: CategorySummary,
    grid: Boolean,
    onGrid: (Boolean) -> Unit,
    action: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text("books · ${category.books.size}", Modifier.weight(1f), style = DeftTypography.title)
            DisplayAction(grid, "book") { onGrid(!grid) }
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OrganizationButton("add books", { action("add") }, icon = DeftActionIcons.Added, primary = true)
            if (!category.isSeries) {
                val sort =
                    category.category.order.name
                        .lowercase()
                        .replace('_', ' ')
                OrganizationButton(sort, { action("order") }, icon = DeftActionIcons.Contents)
            }
            if (category.books.size > 1 && (category.isSeries || category.category.order == CategoryOrder.MANUAL)) {
                OrganizationButton("reorder", { action("reorder") }, icon = DeftActionIcons.List)
            }
        }
    }
}

private fun LazyListScope.categoryMemberItems(
    category: CategorySummary,
    model: OrganizationViewModel,
    grid: Boolean,
    columns: Int,
    selection: MemberBookActions,
) {
    if (category.books.isEmpty()) item { OrganizationEmpty("No books in this category.") }
    if (grid) {
        items(category.books.chunked(columns), key = {
            it
                .first()
                .book.book.id
        }) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { member ->
                    OrganizationBookTile(member.book, Modifier.weight(1f), selection) {
                        if (selection.selectedIds.isEmpty()) CategoryMemberActions(category, member, model)
                    }
                }
                repeat(columns - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    } else {
        items(category.books, key = { it.book.book.id }) { member ->
            CategoryMemberRow(category, member, model, selection, Modifier.animateItem())
        }
    }
}

@Composable
private fun CategoryOverview(
    category: CategorySummary,
    action: (String) -> Unit,
) {
    val details = category.category
    OrganizationPanel {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            CategoryCover(category, Modifier.size(64.dp, 80.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(details.name, style = DeftTypography.headline)
                Text(
                    category.types.joinToString(" · ") { it.name }.ifEmpty { "untyped" },
                    style = DeftTypography.mono,
                    color = LocalDeftColors.current.muted,
                )
            }
        }
        details.description?.takeIf { it.isNotBlank() }?.let { Text(it, style = DeftTypography.body) }
        OrganizationProgress(category.stats, compactLegend = true)
        OrganizationReadingMetrics(category.stats)
        HorizontalDivider(color = LocalDeftColors.current.line)
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            CategoryRatingSummary(category, { action("rating") }, Modifier.weight(1f))
            OrganizationMenu(
                listOf(
                    "edit category" to { action("edit") },
                    "merge category" to { action("merge") },
                    "delete category" to { action("delete") },
                ),
            ) { expand -> OrganizationButton("manage", expand, icon = DeftActionIcons.More) }
        }
    }
}

@Composable
private fun CategoryReview(
    category: CategorySummary,
    model: OrganizationViewModel,
) {
    val suggestions =
        category.books
            .filter { it.membership.suggested }
            .map { it.book.book.id }
            .toSet()
    OrganizationPanel {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(DeftActionIcons.Info, null, tint = LocalDeftColors.current.pausedText)
            Column(Modifier.weight(1f)) {
                Text("${suggestions.size} to review", style = DeftTypography.title)
                Text("Added from series metadata", style = DeftTypography.mono, color = LocalDeftColors.current.muted)
            }
            IconButton({ model.edit { confirmMembers(category.category.id, suggestions) } }) {
                Icon(DeftActionIcons.Check, "confirm all suggestions")
            }
        }
    }
}

private const val MEMBER_GRID_MIN_WIDTH = 360
