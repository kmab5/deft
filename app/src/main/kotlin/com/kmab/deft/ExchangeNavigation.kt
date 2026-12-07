package com.kmab.deft

import androidx.compose.runtime.remember
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.kmab.deft.core.designsystem.rememberDestinationBack
import com.kmab.deft.data.backup.BackupScreen
import com.kmab.deft.data.exchange.ExportScreen
import com.kmab.deft.data.exchange.ReadingImportScreen
import com.kmab.deft.data.matching.MatchingScreen

private const val SELECTED_BOOKS = "exchangeBookIds"

internal fun NavController.openExchange(
    route: String,
    bookIds: Set<Long>,
) {
    navigate(route)
    currentBackStackEntry?.savedStateHandle?.set(SELECTED_BOOKS, bookIds.toLongArray())
}

private fun NavBackStackEntry.selectedBooks(): Set<Long>? = savedStateHandle.get<LongArray>(SELECTED_BOOKS)?.toSet()

internal fun NavGraphBuilder.exchangeGraph(nav: NavController) {
    composable("settings/matching") { entry ->
        val ids = remember(entry) { entry.selectedBooks().orEmpty().toList() }
        MatchingScreen(ids, rememberDestinationBack(nav, entry), onBook = { nav.navigate("book/$it") })
    }
    composable("settings/exchange") { entry ->
        BackupScreen(
            rememberDestinationBack(nav, entry),
            onExport = { nav.navigate("export") },
            onImport = { nav.navigate("settings/import") },
        )
    }
    composable("settings/import") { entry ->
        ReadingImportScreen(rememberDestinationBack(nav, entry))
    }
    composable("export") { entry ->
        val ids = remember(entry) { entry.selectedBooks() }
        ExportScreen(ids, rememberDestinationBack(nav, entry), onMatch = { nav.openExchange("settings/matching", it) })
    }
}
