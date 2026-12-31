package nyx.sdui

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.backhandler.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.setSingletonImageLoaderFactory
import nyx.sdui.image.createImageLoader
import nyx.sdui.components.base.CAction
import nyx.sdui.hardware.CapabilityResult
import nyx.sdui.hardware.QrScanner
import nyx.sdui.screens.AppNoticeDialog
import nyx.sdui.screens.ErrorScreen
import nyx.sdui.screens.LoadingOverlay
import nyx.sdui.screens.LoadingScreen
import nyx.sdui.screens.SmallLoadingIndicator
import nyx.sdui.screens.ServerSelectionScreen
import nyx.sdui.screens.SignInScreen
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import nyx.sdui.screens.SettingsScreen
import nyx.sdui.screens.PageTopBar
import nyx.sdui.ui.ComponentActions
import nyx.sdui.ui.ComponentRenderer
import nyx.sdui.ui.ViewportBucket
import nyx.sdui.ui.theme.SduiTheme
import kotlinx.coroutines.launch

/**
 * The whole app UI, shared by every platform. Platform entry points supply the
 * [MainViewModel] and a [notify] callback for short feedback messages.
 */
@OptIn(ExperimentalComposeUiApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SduiApp(
    viewModel: MainViewModel,
    notify: (String) -> Unit = {},
    qrScanner: QrScanner? = null,
) {
    setSingletonImageLoaderFactory { context -> createImageLoader(context) }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val serverTheme by viewModel.theme.collectAsStateWithLifecycle()
    val darkMode by viewModel.darkMode.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (darkMode) {
        "dark" -> true
        "light" -> false
        else -> systemDark
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.CapabilityFinished -> when (event.result) {
                    is CapabilityResult.Success ->
                        notify("${event.request.capability.name.lowercase().replace('_', ' ')} worked")

                    is CapabilityResult.Cancelled -> notify("Cancelled")
                    // Failures are already shown as a problem dialog by the view model.
                    is CapabilityResult.Failure, is CapabilityResult.Unsupported -> Unit
                }
                is UiEvent.DownloadFinished -> notify(event.message)
            }
        }
    }

    SduiTheme(darkTheme = darkTheme, serverTheme = serverTheme) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
    when (val current = state) {
        UiState.Loading -> LoadingScreen()

        is UiState.ServerSelection -> ServerSelectionScreen(
            state = current,
            onUrlChange = viewModel::selectServerUrl,
            onAutoConnectChange = viewModel::setAutoConnect,
            onConnect = viewModel::connect,
            onScanQr = qrScanner?.let { scanner ->
                {
                    scope.launch {
                        scanner.scan()?.let(viewModel::selectServerUrl)
                    }
                }
            },
        )

        is UiState.SignIn -> SignInScreen(
            state = current,
            onSignIn = viewModel::signIn,
        )

        is UiState.Content -> {
            var showSettings by rememberSaveable { mutableStateOf(false) }
            val language by viewModel.language.collectAsStateWithLifecycle()
            val appearance by viewModel.darkMode.collectAsStateWithLifecycle()
            val exportStatus by viewModel.exportStatus.collectAsStateWithLifecycle()
            val errorReportStatus by viewModel.errorReportStatus.collectAsStateWithLifecycle()

            val livePage = current.page?.live
            LaunchedEffect(livePage) {
                if (livePage != null) viewModel.watchLive(livePage) else viewModel.stopLive()
            }
            androidx.compose.runtime.DisposableEffect(Unit) {
                onDispose { viewModel.stopLive() }
            }

            // Back only walks the page stack (or closes settings). It is
            // consumed even at the root, so it can never leave the app page -
            // not for the sign-in screen, not for the launcher mid-load.
            // NavigationEventHandler (the replacement) is not exposed in commonMain
            // of the Compose version we build against yet.
            @Suppress("DEPRECATION")
            BackHandler(enabled = true) {
                when {
                    showSettings -> showSettings = false
                    current.backStack.isNotEmpty() -> viewModel.navigateBack()
                    else -> Unit
                }
            }
            var pendingDialogAction by remember { mutableStateOf<CAction?>(null) }
            var pendingSheetAction by remember { mutableStateOf<CAction?>(null) }

            fun runAction(action: CAction) {
                action.toast?.let(notify)
                action.request?.let(viewModel::executeCapability)
                action.click?.let { message -> notify(message) }
                action.navigate?.let { route ->
                    viewModel.navigate(route, action.keys, action.payload)
                }
                action.download?.let { route ->
                    viewModel.download(route, action.keys)
                }
            }

            // The actions object is a parameter of every rendered component, so
            // it must keep its identity across recompositions or the whole page
            // recomposes on every state change (loading, notice, ...). It is
            // remembered once; the current [runAction] is read through a state
            // holder instead of being captured.
            val currentRunAction by rememberUpdatedState<(CAction) -> Unit> { action -> runAction(action) }
            val actions = remember(viewModel) {
                object : ComponentActions {
                    override fun onPageDataChanged(id: String, value: String) =
                        viewModel.onPageDataChanged(id, value)

                    override fun pageValue(key: String): String? =
                        viewModel.pageData.string(key)

                    override suspend fun loadIsland(route: String) = viewModel.loadIsland(route)

                    override fun onAction(action: CAction) {
                        if (action.dialog != null) {
                            pendingDialogAction = action
                        } else if (action.bottomSheet != null) {
                            pendingSheetAction = action
                        } else {
                            currentRunAction(action)
                        }
                    }
                }
            }

            Column(Modifier.fillMaxSize()) {
            // Nothing to navigate yet (right after sign-in): the bar would be
            // empty, so only the spinner below is shown.
            if (current.page != null || !current.loading) {
                PageTopBar(
                    title = current.page?.title,
                    canGoBack = current.backStack.isNotEmpty(),
                    onBack = viewModel::navigateBack,
                    onSettings = { showSettings = true },
                )
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                // Measure the window: the size class goes to the server (which may
                // restructure the page), and page content is capped at a comfortable
                // reading width so expanded grids have room without stretching edge
                // to edge on desktop windows and wide web views.
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val bucket = ViewportBucket.fromWidthDp(maxWidth.value)
                    LaunchedEffect(bucket) { viewModel.setViewport(bucket) }
                when {
                    current.error != null -> ErrorScreen(
                        errorTitle = "This page couldn't be loaded",
                        errorMessage = current.error,
                        onRetry = viewModel::retry,
                        onChangeServer = viewModel::changeServer,
                        requestId = current.errorRequestId,
                        onExportReport = {
                            viewModel.exportErrorReport("This page couldn't be loaded", current.error, current.errorRequestId)
                        },
                        exportStatus = errorReportStatus,
                    )

                    // Between sign-in and the first page: the regular overlaid
                    // spinner, with nothing else on screen.
                    current.page == null && current.loading ->
                        LoadingOverlay(slow = false, message = null)

                    else -> Box(Modifier.fillMaxSize()) {
                        current.page?.let { page ->
                            Column(
                                Modifier
                                    .align(Alignment.TopCenter)
                                    .widthIn(max = 1200.dp)
                                    .fillMaxHeight(),
                            ) {
                                if (current.offlineShowingCache) {
                                    Text(
                                        "Showing a saved copy - you're offline. We'll refresh as soon as the server is reachable again.",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(androidx.compose.material3.MaterialTheme.colorScheme.errorContainer)
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                    )
                                }
                                ComponentRenderer(component = page, actions = actions)
                            }
                        }
                        // A request in flight dims the page and blocks it, with the
                        // small spinner (or the big one once the backend is slow)
                        // floating on top - no separate loading page.
                        if (current.loading) {
                            LoadingOverlay(slow = current.loadingSlow)
                        } else if (current.page == null) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                SmallLoadingIndicator(message = "Waiting for the backend\u2026")
                            }
                        }
                    }
                }

                pendingDialogAction?.let { action ->
                    val dialog = action.dialog ?: return@let
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { pendingDialogAction = null },
                        title = { Text(dialog.title) },
                        text = if (dialog.message != null || dialog.content != null) {
                            {
                                androidx.compose.foundation.layout.Column {
                                    dialog.message?.let { Text(it) }
                                    dialog.content?.let { content ->
                                        ComponentRenderer(content, actions)
                                    }
                                }
                            }
                        } else {
                            null
                        },
                        confirmButton = {
                            TextButtonCompat(dialog.confirmText) {
                                pendingDialogAction = null
                                // The confirm action wins; without one, the rest of this action runs.
                                (dialog.confirm ?: action.copy(dialog = null, toast = null)).let(::runAction)
                            }
                        },
                        dismissButton = {
                            TextButtonCompat(dialog.cancelText) { pendingDialogAction = null }
                        },
                    )
                }

                pendingSheetAction?.let { action ->
                    val sheet = action.bottomSheet ?: return@let
                    androidx.compose.material3.ModalBottomSheet(
                        onDismissRequest = { pendingSheetAction = null },
                    ) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 8.dp),
                        ) {
                            sheet.title?.let {
                                Text(it, style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
                            }
                            sheet.message?.let {
                                Text(it, modifier = Modifier.padding(top = 8.dp))
                            }
                            sheet.confirmText?.let { confirmText ->
                                TextButtonCompat(confirmText, Modifier.padding(top = 16.dp)) {
                                    pendingSheetAction = null
                                    val confirm = sheet.confirm ?: action.copy(bottomSheet = null, toast = null)
                                    runAction(confirm)
                                }
                            }
                            TextButtonCompat("Close", Modifier.padding(bottom = 24.dp)) {
                                pendingSheetAction = null
                            }
                        }
                    }
                }

                if (showSettings) {
                    SettingsScreen(
                        username = viewModel.username,
                        language = language,
                        onLanguageChange = viewModel::setLanguage,
                        darkMode = appearance,
                        onDarkModeChange = viewModel::setDarkMode,
                        exportStatus = exportStatus,
                        onExportLogs = viewModel::exportLogs,
                        onLogout = {
                            showSettings = false
                            viewModel.logout()
                        },
                        onClose = { showSettings = false },
                    )
                }
                }
            }
            }
        }

        is UiState.Error -> {
            val errorReportStatus by viewModel.errorReportStatus.collectAsStateWithLifecycle()
            ErrorScreen(
                errorTitle = current.title,
                errorMessage = current.message,
                onChangeServer = viewModel::changeServer,
                requestId = current.requestId,
                onExportReport = { viewModel.exportErrorReport(current.title, current.message, current.requestId) },
                exportStatus = errorReportStatus,
            )
        }
    }

    notice?.let { AppNoticeDialog(it, onDismiss = viewModel::dismissNotice) }
    }
    }
}

@Composable
private fun TextButtonCompat(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    androidx.compose.material3.TextButton(onClick = onClick, modifier = modifier) {
        Text(text)
    }
}
