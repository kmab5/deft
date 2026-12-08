package com.kmab.deft

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.kmab.deft.core.designsystem.DeftBottomBar
import com.kmab.deft.core.designsystem.DeftMotion
import com.kmab.deft.core.designsystem.DeftNoticeHost
import com.kmab.deft.core.designsystem.DeftScreenMenu
import com.kmab.deft.core.designsystem.DeftTopBar
import com.kmab.deft.core.designsystem.LocalDeftColors
import com.kmab.deft.core.designsystem.LocalDeftNoticeState
import com.kmab.deft.core.designsystem.rememberDeftNoticeState
import com.kmab.deft.data.backup.RestoreFolderPrompt
import com.kmab.deft.data.backup.RestoreFoldersEntry
import com.kmab.deft.data.updates.UpdateLaunchPrompt
import com.kmab.deft.data.updates.UpdatesPanel
import com.kmab.deft.feature.book.ReadingReturn
import com.kmab.deft.feature.book.bookGraph
import com.kmab.deft.feature.library.ScanDetailsSheet
import com.kmab.deft.feature.library.libraryGraph
import com.kmab.deft.feature.notes.NotesPane
import com.kmab.deft.feature.organization.organizationGraph
import com.kmab.deft.feature.reader.ReadingVisit
import com.kmab.deft.feature.settings.settingsGraph
import com.kmab.deft.feature.stats.StatsScreen
import com.kmab.deft.library.scanner.ScanDetails
import com.kmab.deft.library.scanner.ScanReport
import com.kmab.deft.library.scanner.ScanReportStore
import com.kmab.deft.library.scanner.ScanStatus
import com.kmab.deft.library.scanner.ScanStatusObserver

private val NoticeMemorySaver =
    listSaver<ScanNoticeMemory, String>(
        save = { listOf(it.initialized.toString(), it.handledId.orEmpty()) },
        restore = { ScanNoticeMemory(it[0].toBoolean(), it[1].ifEmpty { null }) },
    )

@Composable
internal fun DeftApp(
    observer: ScanStatusObserver,
    reports: ScanReportStore,
    onRead: (Long) -> Unit,
    onOpenNote: (Long, String) -> Unit,
    completedBook: Long? = null,
    onCompletionHandled: () -> Unit = {},
    returnedVisit: ReadingVisit? = null,
    onReturnHandled: () -> Unit = {},
    completedVisitStart: Long? = null,
    openedFile: OpenedFileState = OpenedFileState.Idle,
    onReadOpenedFile: (Long) -> Unit = onRead,
    onOpenedFileHandled: (OpenedFileState) -> Unit = {},
) {
    val notices = rememberDeftNoticeState()
    val scan by observer.status.collectAsStateWithLifecycle(ScanStatus())
    var memory by rememberSaveable(stateSaver = NoticeMemorySaver) { mutableStateOf(ScanNoticeMemory()) }
    var selectedReport by remember { mutableStateOf<ReportSelection?>(null) }
    var outcomeNotice by remember { mutableStateOf<Long?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val listener =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) memory = memory.endForegroundSession()
            }
        lifecycle.addObserver(listener)
        onDispose { lifecycle.removeObserver(listener) }
    }
    LaunchedEffect(scan) {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@LaunchedEffect
        val decision = scanNoticeDecision(memory, scan, System.currentTimeMillis())
        memory = decision.memory
        if (scan.isScanning) outcomeNotice?.let(notices::dismiss)
        if (decision.show) {
            val notice = scan.outcomeNotice()
            val selection = scan.reportSelection()
            outcomeNotice =
                notices.show(
                    notice.title,
                    notice.kind,
                    actionLabel = "scan details",
                    onAction = { selectedReport = selection },
                    detail = notice.detail,
                )
        }
    }
    CompositionLocalProvider(LocalDeftNoticeState provides notices) {
        Surface(Modifier.fillMaxSize(), color = LocalDeftColors.current.bg) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                val navController = rememberNavController()
                RestoreFolderPrompt {
                    navController.navigate("settings/exchange") { launchSingleTop = true }
                }
                UpdateLaunchPrompt()
                OpenedFileEffect(openedFile, notices, navController, onReadOpenedFile, onOpenedFileHandled)
                LaunchedEffect(completedBook) {
                    completedBook?.let {
                        navController.navigate("book/$it?celebrate=true&visitStart=${completedVisitStart ?: -1L}") {
                            popUpTo("books") { inclusive = false }
                            launchSingleTop = true
                        }
                        onCompletionHandled()
                    }
                }
                val openDetails: () -> Unit = {
                    if (scan.isFinished || scan.report != null) {
                        selectedReport = scan.reportSelection()
                    }
                }
                DeftNavigation(navController, openDetails, onRead, onOpenNote, scan.isFinished || scan.report != null) {
                    returnedVisit?.let { visit ->
                        ReadingReturn(visit.bookId, visit.startedAt, onReturnHandled, { record ->
                            if (navController.currentBackStackEntry?.arguments?.getLong("bookId") != visit.bookId) {
                                navController.navigate("book/${visit.bookId}") { launchSingleTop = true }
                            }
                            navController.currentBackStackEntry?.savedStateHandle?.set(
                                "personalRecords",
                                ArrayList(record),
                            )
                        })
                    }
                    DeftNoticeHost(notices, Modifier.align(Alignment.BottomCenter), paused = selectedReport != null)
                }
            }
        }
        selectedReport?.let { report -> ReportPopup(report, reports) { selectedReport = null } }
    }
}

@Composable
private fun DeftNavigation(
    navController: NavHostController,
    openDetails: () -> Unit,
    onRead: (Long) -> Unit,
    onOpenNote: (Long, String) -> Unit,
    hasScanDetails: Boolean,
    overlay: @Composable BoxScope.() -> Unit,
) {
    val entry by navController.currentBackStackEntryAsState()
    val tabs = topLevelRoutes
    val selected = tabs.indexOf(entry?.destination?.route)
    val selectTab: (Int) -> Unit = { index ->
        navController.navigate(tabs[index]) {
            popUpTo("books") { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            NavHost(
                navController,
                startDestination = "books",
                modifier = Modifier.fillMaxSize().testTag("main_pages").topLevelSwipe(selected, selectTab),
                enterTransition = {
                    val from = tabs.indexOf(initialState.destination.route)
                    val to = tabs.indexOf(targetState.destination.route)
                    if (from >= 0 && to >= 0) {
                        slideInHorizontally(tween(DeftMotion.MEDIUM)) { if (to > from) it else -it }
                    } else {
                        fadeIn(tween(DeftMotion.MEDIUM))
                    }
                },
                exitTransition = {
                    val from = tabs.indexOf(initialState.destination.route)
                    val to = tabs.indexOf(targetState.destination.route)
                    if (from >= 0 && to >= 0) {
                        slideOutHorizontally(tween(DeftMotion.MEDIUM)) { if (to > from) -it else it }
                    } else {
                        fadeOut(tween(DeftMotion.MEDIUM))
                    }
                },
            ) {
                val matchBooks: (Set<Long>) -> Unit = { navController.openExchange("settings/matching", it) }
                libraryGraph(
                    navController,
                    onScanDetails = openDetails,
                    onRead = onRead,
                    onMatch = matchBooks,
                    onExport = { navController.openExchange("export", it) },
                )
                bookGraph(navController, onRead, onOpenNote, matchBooks)
                organizationGraph(
                    navController,
                    openDetails,
                    hasScanDetails,
                ) { navController.openExchange("export", it) }
                settingsGraph(navController, onScanDetails = openDetails, updates = { UpdatesPanel() }) {
                    RestoreFoldersEntry { navController.navigate("settings/exchange") }
                }
                exchangeGraph(navController)
                composable("stats") {
                    Column(Modifier.fillMaxSize().testTag("stats_screen")) {
                        DeftTopBar("stats", actions = {
                            DeftScreenMenu(
                                { navController.navigate("settings") },
                                openDetails.takeIf { hasScanDetails },
                            )
                        })
                        StatsScreen(onOpenGoals = { navController.navigate("settings/goals") })
                    }
                }
                composable("notes") {
                    Column(Modifier.fillMaxSize()) {
                        DeftTopBar("notes", actions = {
                            DeftScreenMenu(
                                { navController.navigate("settings") },
                                openDetails.takeIf { hasScanDetails },
                            )
                        })
                        NotesPane(onOpenNote) { _, pane -> pane(Modifier.weight(1f)) }
                    }
                }
            }
            overlay()
        }
        if (selected >= 0) {
            DeftBottomBar(selected, selectTab, destinations = tabs.indices.toList())
        }
    }
}

@Composable
private fun ReportPopup(
    selection: ReportSelection,
    reports: ScanReportStore,
    onDismiss: () -> Unit,
) {
    var details by remember(selection.id) { mutableStateOf<ScanDetails?>(null) }
    var loading by remember(selection.id) { mutableStateOf(true) }
    LaunchedEffect(selection.id) {
        if (selection.id == null) {
            loading = false
        } else {
            reports.observe(selection.id).collect {
                details = it
                loading = false
            }
        }
    }
    ScanDetailsSheet(selection.report, details, onDismiss, isLoading = loading)
}

private data class ReportSelection(
    val report: ScanReport?,
    val id: String?,
)

private fun ScanStatus.reportSelection(): ReportSelection =
    ReportSelection(report, if (report != null) report?.reportId else workId)
