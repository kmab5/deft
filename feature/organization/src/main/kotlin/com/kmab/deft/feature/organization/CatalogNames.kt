package com.kmab.deft.feature.organization

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kmab.deft.core.designsystem.DeftButton
import com.kmab.deft.library.organization.AuthorSummary

@Composable
internal fun CatalogNames(
    author: AuthorSummary,
    model: OrganizationViewModel,
    close: () -> Unit,
) {
    val busy by model.busy.collectAsStateWithLifecycle()
    val catalogs = listOf("Goodreads", "Hardcover", "StoryGraph")
    var names by rememberSaveable(author.author.id) {
        mutableStateOf(ArrayList(catalogs.map { author.catalogNames[it.lowercase()].orEmpty() }))
    }
    OrganizationSheet("catalog names", close, model) {
        Text("Choose an author name for each catalog export. Leave it blank to use the default.")
        catalogs.forEachIndexed { index, label ->
            OutlinedTextField(
                names[index],
                { value -> names = ArrayList(names).apply { set(index, value) } },
                Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(label) },
            )
        }
        DeftButton(
            "save names",
            {
                model.edit(close) {
                    val preferences = catalogs.mapIndexed { index, label -> label.lowercase() to names[index] }.toMap()
                    setCatalogNames(author.author.id, preferences)
                }
            },
            enabled = !busy && names.all { it.length <= MAX_NAME_LENGTH },
        )
    }
}
