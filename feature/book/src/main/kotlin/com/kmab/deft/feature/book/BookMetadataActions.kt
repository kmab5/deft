package com.kmab.deft.feature.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.database.entity.BookContributorEntity
import com.kmab.deft.core.database.entity.BookIdentifierEntity
import com.kmab.deft.core.database.model.BookDetails
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.core.designsystem.DeftButtonStyle
import com.kmab.deft.core.designsystem.DeftSheet
import com.kmab.deft.core.designsystem.DeftTypography
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.core.model.normalizedIdentifierValue

data class BookMetadataActions(
    val identifier: (BookIdentifierEntity?, BookIdentifierEntity?) -> Unit,
    val contributor: (BookContributorEntity?, BookContributorEntity?) -> Unit,
    val authors: (List<String>?) -> Unit = {},
)

@Composable
internal fun BookMetadataPanel(
    details: BookDetails,
    actions: BookMetadataActions,
    busy: Boolean,
) {
    var identifier by remember { mutableStateOf<BookIdentifierEntity?>(null) }
    var contributor by remember { mutableStateOf<BookContributorEntity?>(null) }
    val id = details.book.id
    AuthorCreditEditor(details, actions.authors, busy)
    DetailSection("local identifiers", DeftActionIcons.Info) {
        details.identifiers.forEach {
            DeftButton(
                "${it.provider} · ${it.kind} · ${it.scope}\n${it.value}",
                { identifier = it },
                style = DeftButtonStyle.Text,
            )
        }
        DeftButton("add identifier", {
            identifier = BookIdentifierEntity(id, "isbn", "isbn13", "edition", "")
        }, enabled = !busy)
    }
    DetailSection("other contributors", DeftActionIcons.Info) {
        details.contributors.forEach {
            DeftButton("${it.role} · ${it.name}", { contributor = it }, style = DeftButtonStyle.Text)
        }
        DeftButton("add contributor", { contributor = BookContributorEntity(id, -1, "", "") }, enabled = !busy)
    }
    identifier?.let { row ->
        IdentifierEditor(row, { identifier = null }) {
            actions.identifier(row.takeIf { it.value.isNotEmpty() }, it)
            identifier = null
        }
    }
    contributor?.let { row ->
        ContributorEditor(row, { contributor = null }) {
            actions.contributor(row.takeIf { it.position >= 0 }, it)
            contributor = null
        }
    }
}

@Composable
private fun AuthorCreditEditor(
    details: BookDetails,
    save: (List<String>?) -> Unit,
    busy: Boolean,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    DeftButton("edit author credits", { open = true }, style = DeftButtonStyle.Secondary, enabled = !busy)
    if (open) {
        var names by rememberSaveable { mutableStateOf(details.authorCredits.joinToString("\n")) }
        DeftSheet({ open = false }) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("author credits", style = DeftTypography.title)
                OutlinedTextField(
                    names,
                    { names = it },
                    Modifier.fillMaxWidth(),
                    label = { Text("one author per line") },
                )
                DeftButton("save", {
                    save(names.lines().map(String::trim).filter(String::isNotEmpty))
                    open = false
                })
                DeftButton("use credits from file", {
                    save(null)
                    open = false
                }, style = DeftButtonStyle.Secondary)
                DeftButton("cancel", { open = false }, style = DeftButtonStyle.Text)
            }
        }
    }
}

@Composable
private fun IdentifierEditor(
    row: BookIdentifierEntity,
    dismiss: () -> Unit,
    save: (BookIdentifierEntity?) -> Unit,
) {
    var provider by rememberSaveable { mutableStateOf(row.provider) }
    var kind by rememberSaveable { mutableStateOf(row.kind) }
    var scope by rememberSaveable { mutableStateOf(row.scope) }
    var value by rememberSaveable { mutableStateOf(row.value) }
    val normalizedValue = normalizedIdentifierValue(provider, kind, value)
    DeftSheet(dismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("book identifier", style = DeftTypography.title)
            IdentifierPresets { preset ->
                provider = preset.provider
                kind = preset.kind
                scope = preset.scope
            }
            MetadataField("provider", provider) { provider = it }
            MetadataField("identifier kind", kind) { kind = it }
            ScopePicker(scope) { scope = it }
            MetadataField("value", value) { value = it }
            if (value.isNotBlank() && normalizedValue == null) Text("Check the identifier value for this type.")
            DeftButton("save", {
                save(
                    row.copy(
                        provider = provider.trim().lowercase(),
                        kind = kind.trim().lowercase(),
                        scope = scope,
                        value = requireNotNull(normalizedValue),
                    ),
                )
            }, enabled = provider.isNotBlank() && kind.isNotBlank() && normalizedValue != null)
            if (row.value.isNotEmpty()) DeftButton("remove identifier", { save(null) }, style = DeftButtonStyle.Text)
            DeftButton("cancel", dismiss, style = DeftButtonStyle.Text)
        }
    }
}

private data class IdentifierPreset(
    val label: String,
    val provider: String,
    val kind: String,
    val scope: String,
)

private val identifierPresets =
    listOf(
        IdentifierPreset("ISBN-10", "isbn", "isbn10", "edition"),
        IdentifierPreset("ISBN-13", "isbn", "isbn13", "edition"),
        IdentifierPreset("Open Library edition", "openlibrary", "edition", "edition"),
        IdentifierPreset("Open Library work", "openlibrary", "work", "work"),
        IdentifierPreset("Amazon ASIN", "amazon", "asin", "edition"),
        IdentifierPreset("Goodreads book", "goodreads", "book", "edition"),
        IdentifierPreset("Hardcover book", "hardcover", "book", "work"),
        IdentifierPreset("Hardcover edition", "hardcover", "edition", "edition"),
        IdentifierPreset("StoryGraph edition", "storygraph", "edition", "edition"),
        IdentifierPreset("Royal Road fiction", "royalroad", "fiction", "serial"),
    )

@Composable
private fun IdentifierPresets(select: (IdentifierPreset) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        DeftButton("choose identifier type", { open = true }, style = DeftButtonStyle.Secondary)
        DropdownMenu(open, { open = false }) {
            identifierPresets.forEach { preset ->
                DropdownMenuItem(text = { Text(preset.label) }, onClick = {
                    select(preset)
                    open = false
                })
            }
        }
    }
}

@Composable
private fun ScopePicker(
    scope: String,
    select: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        DeftButton("scope · $scope", { open = true }, style = DeftButtonStyle.Secondary)
        DropdownMenu(open, { open = false }) {
            listOf("work", "edition", "serial").forEach {
                DropdownMenuItem(text = { Text(it) }, onClick = {
                    select(it)
                    open = false
                })
            }
        }
    }
}

@Composable
private fun ContributorEditor(
    row: BookContributorEntity,
    dismiss: () -> Unit,
    save: (BookContributorEntity?) -> Unit,
) {
    var role by rememberSaveable { mutableStateOf(row.role) }
    var name by rememberSaveable { mutableStateOf(row.name) }
    DeftSheet(dismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("book contributor", style = DeftTypography.title)
            MetadataField("role (e.g. translator)", role) { role = it }
            MetadataField("credited name", name) { name = it }
            DeftButton("save", {
                save(row.copy(role = role.trim(), name = name.trim()))
            }, enabled = role.isNotBlank() && !role.trim().equals("author", true) && name.isNotBlank())
            if (row.position >= 0) DeftButton("remove contributor", { save(null) }, style = DeftButtonStyle.Text)
            DeftButton("cancel", dismiss, style = DeftButtonStyle.Text)
        }
    }
}

@Composable
private fun MetadataField(
    label: String,
    value: String,
    change: (String) -> Unit,
) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true)
}
