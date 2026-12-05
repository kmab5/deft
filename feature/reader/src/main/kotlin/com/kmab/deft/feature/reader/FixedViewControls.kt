package com.kmab.deft.feature.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.kmab.deft.core.designsystem.icons.DeftActionIcons
import com.kmab.deft.core.model.FixedFit
import com.kmab.deft.format.fixed.PageSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FixedFitControls(
    fit: FixedFit,
    zoomPercent: Int,
    select: (FixedFit) -> Unit,
    zoom: (Float) -> Unit,
) {
    Text("Fit ${fit.name.lowercase()}", style = MaterialTheme.typography.labelMedium)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FixedFit.entries.forEach { mode ->
                val icon =
                    when (mode) {
                        FixedFit.WIDTH -> DeftActionIcons.FitWidth
                        FixedFit.HEIGHT -> DeftActionIcons.FitHeight
                        FixedFit.PAGE -> DeftActionIcons.FitPage
                    }
                FilledTonalIconToggleButton(checked = fit == mode, onCheckedChange = { select(mode) }) {
                    Icon(icon, "Fit ${mode.name.lowercase()}")
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { zoom(1f / ACCESSIBLE_ZOOM_STEP) }, enabled = zoomPercent > FIT_ZOOM_PERCENT) {
                Icon(DeftActionIcons.ZoomOut, "Zoom out")
            }
            Text("$zoomPercent%", style = MaterialTheme.typography.labelLarge)
            IconButton(onClick = { zoom(ACCESSIBLE_ZOOM_STEP) }, enabled = zoomPercent < MAX_ZOOM * FIT_ZOOM_PERCENT) {
                Icon(DeftActionIcons.ZoomIn, "Zoom in")
            }
        }
    }
}

@Composable
internal fun FixedInlineJump(
    source: PageSource,
    jump: (Int) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var matches by remember { mutableStateOf<List<FixedPageMatch>?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    val submit = {
        keyboard?.hide()
        submitted = query.trim()
    }
    LaunchedEffect(source, submitted) {
        val term = submitted
        if (term.isNotEmpty()) {
            val destinations = withContext(Dispatchers.IO) { source.findPages(term) }
            if (destinations.size == 1) jump(destinations.first().page) else matches = destinations
        }
    }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            query,
            {
                query = it
                submitted = ""
                matches = null
            },
            Modifier.weight(1f),
            label = { Text("Go to page") },
            placeholder = { Text("Page, label or contents title") },
            singleLine = true,
            isError = matches?.isEmpty() == true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { submit() }),
        )
        FilledTonalIconButton(onClick = submit, enabled = query.isNotBlank()) {
            Icon(DeftActionIcons.ChevronRight, "Go to page")
        }
    }
    when {
        submitted.isNotEmpty() && matches == null -> Text("Finding page…")
        matches?.isEmpty() == true -> Text("No matching pages.")
        else -> FixedJumpChoices(matches.orEmpty(), jump)
    }
}

private const val INLINE_PAGE_SIZE = 8

@Composable
private fun FixedJumpChoices(
    matches: List<FixedPageMatch>,
    jump: (Int) -> Unit,
) {
    var first by remember(matches) { mutableIntStateOf(0) }
    matches.subList(first, minOf(first + INLINE_PAGE_SIZE, matches.size)).forEach { match ->
        TextButton(onClick = { jump(match.page) }) { Text(match.caption()) }
    }
    if (matches.size > INLINE_PAGE_SIZE) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { first -= INLINE_PAGE_SIZE }, enabled = first > 0) { Text("Previous") }
            Text("${first + 1}–${minOf(first + INLINE_PAGE_SIZE, matches.size)} of ${matches.size}")
            TextButton(onClick = { first += INLINE_PAGE_SIZE }, enabled = first + INLINE_PAGE_SIZE < matches.size) {
                Text("Next")
            }
        }
    }
}
