package com.kmab.deft

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavHostController
import com.kmab.deft.core.designsystem.DeftNoticeKind
import com.kmab.deft.core.designsystem.DeftNoticeState
import com.kmab.deft.library.scanner.OpenedBookResult

internal const val UNSUPPORTED_FILE = "Deft can't open this kind of file."

// Matches what Book details says when a protected book's read action is chosen.
internal const val PROTECTED_FILE = "This file is DRM-protected. Deft can't open it."

/** Shows a file opened from another app as it is prepared, then reads it or explains why it can't. */
@Composable
internal fun OpenedFileEffect(
    state: OpenedFileState,
    notices: DeftNoticeState,
    navController: NavHostController,
    onRead: (Long) -> Unit,
    onHandled: (OpenedFileState) -> Unit,
) {
    var openingNotice by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(state) {
        openingNotice?.let(notices::dismiss)
        openingNotice = null
        when (state) {
            OpenedFileState.Idle -> Unit
            is OpenedFileState.Opening ->
                openingNotice = notices.show(state.name?.let { "Opening $it…" } ?: "Opening book…")
            is OpenedFileState.Finished -> {
                when (val result = state.result) {
                    is OpenedBookResult.Ready -> {
                        // Closing the book returns to the library, whatever screen Deft last showed.
                        navController.popBackStack("books", inclusive = false)
                        onRead(result.bookId)
                    }
                    is OpenedBookResult.Protected -> {
                        navController.navigate("book/${result.bookId}") {
                            popUpTo("books")
                            launchSingleTop = true
                        }
                        notices.show(PROTECTED_FILE)
                    }
                    OpenedBookResult.Unsupported -> notices.show(UNSUPPORTED_FILE, DeftNoticeKind.Error)
                    is OpenedBookResult.Failed -> notices.show(result.message, DeftNoticeKind.Error)
                }
                onHandled(state)
            }
        }
    }
}
