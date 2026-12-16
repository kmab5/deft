package com.kmab.deft.feature.book

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.kmab.deft.core.designsystem.DeftNoticeKind
import com.kmab.deft.core.designsystem.LocalDeftNoticeState
import com.kmab.deft.core.designsystem.popDestination
import com.kmab.deft.core.designsystem.rememberDestinationBack
import com.kmab.deft.feature.notes.NotesPane
import kotlinx.coroutines.launch

private val bookArguments =
    listOf(
        navArgument("bookId") { type = NavType.LongType },
        navArgument("visitStart") {
            type = NavType.LongType
            defaultValue = -1L
        },
        navArgument("celebrate") {
            type = NavType.BoolType
            defaultValue = false
        },
    )

fun NavGraphBuilder.bookGraph(
    navController: NavController,
    onRead: (Long) -> Unit,
    onOpenNote: (Long, String) -> Unit,
    onMatch: (Set<Long>) -> Unit = {},
) {
    composable(
        "book/{bookId}?celebrate={celebrate}&visitStart={visitStart}",
        arguments = bookArguments,
    ) { entry ->
        val onBack = rememberDestinationBack(navController, entry)
        val viewModel: BookDetailViewModel = hiltViewModel()
        val state by viewModel.state.collectAsStateWithLifecycle()
        val notices = LocalDeftNoticeState.current
        BookNotices(state, viewModel, navController, entry)
        val opening: BookOpeningViewModel = hiltViewModel()
        val preparing by opening.preparing.collectAsStateWithLifecycle()
        val activeBooks by opening.activeBooks.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        val reportError: (String) -> Unit = { notices?.show(it, DeftNoticeKind.Error) }
        val bookId = requireNotNull(entry.arguments).getLong("bookId")
        val savedRecords = entry.savedStateHandle.getStateFlow("personalRecords", arrayListOf<String>())
        val record by savedRecords.collectAsStateWithLifecycle()
        NotesPane(onOpenNote, bookId) { count, pane ->
            BookDetailScreen(
                state,
                onBack,
                {
                    state.details?.let { book ->
                        scope.launch {
                            opening.openWhenReady(
                                book,
                                { entry.lifecycle.currentState },
                                onRead,
                                reportError,
                            )
                        }
                    }
                },
                { state.details?.book?.let { viewModel.setIgnored(!it.ignored) } },
                viewModel::forget,
                viewModel.actions,
                BookOrganizationLinks(
                    openAuthor = { navController.navigate("author/$it") },
                    openCategory = { navController.navigate("category/$it") },
                    openBook = { navController.navigate("book/$it") },
                ),
                metadataActions = viewModel.metadataActions,
                preparing = preparing,
                backgroundPreparation = state.details?.book?.contentHash in activeBooks,
                onMatch = { onMatch(setOf(bookId)) },
                annotationCount = count,
                notes = pane,
                personalRecord = record,
                clearRecord = { entry.savedStateHandle["personalRecords"] = arrayListOf<String>() },
            )
        }
        BookCompletion(state, viewModel)
    }
}

@androidx.compose.runtime.Composable
private fun BookCompletion(
    state: BookDetailState,
    viewModel: BookDetailViewModel,
) {
    val details = state.details
    val snapshot = state.tracking
    if (state.celebrate && details != null && snapshot != null) {
        val attempt = snapshot.latest
        if (attempt?.outcome != com.kmab.deft.core.model.ReadThroughOutcome.FINISHED) return
        val moment by androidx.compose.runtime.produceState<com.kmab.deft.feature.celebrate.FinishMoment?>(
            null,
            attempt.id,
        ) {
            value =
                milestoneOr(
                    com.kmab.deft.feature.celebrate
                        .FinishMoment(),
                ) { viewModel.finishMoment(attempt) }
        }
        val result = moment ?: return
        val notices = LocalDeftNoticeState.current
        LaunchedEffect(attempt.id, result) {
            if ((!state.celebrations || !android.animation.ValueAnimator.areAnimatorsEnabled()) &&
                result.subtitle != null
            ) {
                notices?.show("${result.headline} ${result.subtitle}", DeftNoticeKind.Success)
            }
        }
        val start = attempt.startedAt.atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        val end = attempt.endedAt?.atZone(attempt.endZoneOffsetSeconds.recordedZone())?.toLocalDate()
        val days =
            if (end != null) {
                (
                    java.time.temporal.ChronoUnit.DAYS
                        .between(start, end) + 1
                ).coerceAtLeast(1).toInt()
            } else {
                1
            }
        com.kmab.deft.feature.celebrate.FinishCelebration(
            details.book.id,
            details.book.titleOverride ?: details.book.title,
            details.authorsDisplay,
            snapshot.activeSeconds,
            snapshot.sessionCount,
            days,
            state.celebrations,
            attempt.rating,
            snapshot.assessment.favorite,
            { value -> viewModel.actions.readRating(attempt.id, value) },
            viewModel.actions.favorite,
            viewModel::dismissCelebration,
            coverPath = details.book.coverOverridePath ?: details.book.coverPath,
            busy = state.busy,
            moment = result,
        )
    }
}

@androidx.compose.runtime.Composable
private fun BookNotices(
    state: BookDetailState,
    viewModel: BookDetailViewModel,
    navController: NavController,
    entry: androidx.navigation.NavBackStackEntry,
) {
    val notices = LocalDeftNoticeState.current
    LaunchedEffect(state.error, state.forgotten) {
        state.error?.let { message ->
            if (notices != null) {
                notices.show(message, DeftNoticeKind.Error)
                viewModel.dismissError()
            }
        }
        if (state.forgotten) {
            notices?.show("Book forgotten. Its original file is unchanged.")
            navController.popDestination(entry)
        }
    }
}
