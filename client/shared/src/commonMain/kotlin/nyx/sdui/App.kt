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
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.backhandler.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.setSingletonImageLoaderFactory
import nyx.sdui.image.createImageLoader
import nyx.sdui.components.base.CAction
import nyx.sdui.hardware.CapabilityResult
import nyx.sdui.hardware.QrScanner
import nyx.sdui.screens.ErrorScreen
import nyx.sdui.screens.BigLoadingIndicator
import nyx.sdui.screens.LoadingScreen
import nyx.sdui.screens.SmallLoadingIndicator
import nyx.sdui.screens.ServerSelectionScreen
import nyx.sdui.screens.SignInScreen
import androidx.compose.foundation.layout.padding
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
                is UiEvent.CapabilityFinished -> notify(
                    when (event.result) {
                        is CapabilityResult.Success ->
                            "${event.request.capability.name.lowercase().replace('_', ' ')} worked"

                        is CapabilityResult.Cancelled -> "Cancelled"
                        is CapabilityResult.Failure, is CapabilityResult.Unsupported ->
                            "That didn't work just now. Please try again."
                    },
                )
                is UiEvent.DownloadFinished -> notify(event.message)
            }
        }
    }

    SduiTheme(darkTheme = darkTheme, serverTheme = serverTheme) {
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

            BackHandler(enabled = current.backStack.isNotEmpty() || showSettings) {
                if (showSettings) showSettings = false else viewModel.navigateBack()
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

            val actions = remember(viewModel, notify) {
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
                            runAction(action)
                        }
                    }
                }
            }

            Column(Modifier.fillMaxSize()) {
            PageTopBar(
                title = current.page?.title,
                canGoBack = current.backStack.isNotEmpty(),
                onBack = viewModel::navigateBack,
                onSettings = { showSettings = true },
            )
            Box(Modifier.fillMaxWidth().weight(1f)) {
                // Measure the window: the size class goes to the server (which may
                // restructure the page), and page content is capped at the expanded
                // breakpoint so it stays readable instead of stretching edge to
                // edge on tablets, desktop windows and wide web views.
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

                    else -> Box(Modifier.fillMaxSize()) {
                        current.page?.let { page ->
                            Column(
                                Modifier
                                    .align(Alignment.TopCenter)
                                    .widthIn(max = 840.dp)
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
    }
}

/**
 * Swallows every pointer event before it reaches the page below, so the dimmed
 * content is visible but non-interactive while a request runs.
 */
private fun Modifier.blockPointerInput(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent().changes.forEach { it.consume() }
        }
    }
}

/**
 * Loading state drawn on top of the page instead of replacing it: a scrim that
 * blocks interaction, plus the small spinner (or the big, unmissable one once
 * the backend has been waiting for its service for a while).
 */
@Composable
private fun LoadingOverlay(slow: Boolean) {
    Box(
        Modifier
            .fillMaxSize()
            .blockPointerInput()
            .background(androidx.compose.material3.MaterialTheme.colorScheme.scrim.copy(alpha = 0.30f)),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Surface(
            shape = androidx.compose.material3.MaterialTheme.shapes.extraLarge,
            tonalElevation = 6.dp,
            shadowElevation = 6.dp,
        ) {
            if (slow) {
                BigLoadingIndicator(Modifier.padding(28.dp))
            } else {
                SmallLoadingIndicator(
                    message = "Waiting for the backend\u2026",
                    modifier = Modifier.padding(20.dp),
                )
            }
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
