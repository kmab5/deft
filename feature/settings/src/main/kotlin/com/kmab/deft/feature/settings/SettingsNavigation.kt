package com.kmab.deft.feature.settings

import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.kmab.deft.core.designsystem.rememberDestinationBack
import com.kmab.deft.feature.readersettings.ReaderSettingsScreen

/** The default updates slot. Its identity tells the About screen to leave the section out. */
private val noUpdates: @Composable () -> Unit = {}

/**
 * [updates] draws the whole updates section of the About screen, heading included, so this module needs no
 * dependency on the code that checks for releases.
 */
fun NavGraphBuilder.settingsGraph(
    navController: NavController,
    onScanDetails: () -> Unit = {},
    updates: @Composable () -> Unit = noUpdates,
    restoreFolders: @Composable () -> Unit = {},
) {
    composable("settings") { entry ->
        val onBack = rememberDestinationBack(navController, entry)
        SettingsHomeScreen(
            onBack,
            { navController.navigate("settings/library") },
            { navController.navigate("settings/reader") },
            { navController.navigate("settings/tracking") },
            { navController.navigate("settings/appearance") },
            { navController.navigate("settings/about") },
            { navController.navigate("settings/goals") },
            { navController.navigate("settings/matching") },
            { navController.navigate("settings/exchange") },
            { navController.navigate("settings/storage") },
        )
    }
    composable("settings/storage") { entry ->
        ConversionStorageScreen(rememberDestinationBack(navController, entry))
    }
    composable("settings/goals") { entry ->
        GoalsSettingsScreen(rememberDestinationBack(navController, entry))
    }
    composable("settings/tracking") { entry ->
        TrackingSettingsScreen(rememberDestinationBack(navController, entry))
    }
    composable("settings/appearance") { entry ->
        AppearanceSettingsScreen(rememberDestinationBack(navController, entry))
    }
    composable("settings/about") { entry ->
        AboutScreen(
            onBack = rememberDestinationBack(navController, entry),
            updates = updates.takeUnless { it === noUpdates },
        )
    }
    composable("settings/library") { entry ->
        LibrarySettingsScreen(
            onBack = rememberDestinationBack(navController, entry),
            onScanDetails = onScanDetails,
            restoreFolders = restoreFolders,
            onIgnoredBooks = { navController.navigate("settings/library/ignored") },
        )
    }
    composable("settings/reader") { entry ->
        ReaderSettingsScreen(onBack = rememberDestinationBack(navController, entry))
    }
    composable("settings/library/ignored") { entry ->
        IgnoredBooksScreen(onBack = rememberDestinationBack(navController, entry), onOpenBook = {
            navController.navigate("book/$it")
        })
    }
}
