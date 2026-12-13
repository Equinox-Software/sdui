package nyx.sdui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import nyx.sdui.screens.ErrorScreen
import nyx.sdui.screens.BigLoadingScreen
import nyx.sdui.screens.LoadingScreen
import nyx.sdui.screens.SmallLoadingIndicator
import nyx.sdui.screens.ServerSelectionScreen
import nyx.sdui.screens.SignInScreen
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import nyx.sdui.screens.SettingsScreen
import nyx.sdui.ui.ComponentActions
import nyx.sdui.ui.ComponentRenderer
import nyx.sdui.ui.theme.SduiTheme
import kotlinx.coroutines.launch

/**
 * The whole app UI, shared by every platform. Platform entry points supply the
 * [MainViewModel] and a [notify] callback for short feedback messages.
 */
@OptIn(ExperimentalComposeUiApi::class)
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
            val actions = remember(viewModel, notify) {
                object : ComponentActions {
                    override fun onPageDataChanged(id: String, value: String) =
                        viewModel.onPageDataChanged(id, value)

                    override fun pageValue(key: String): String? =
                        viewModel.pageData[key]?.toString()

                    override fun onAction(action: CAction) {
                        action.request?.let(viewModel::executeCapability)
                        action.click?.let { message -> notify(message) }
                        action.navigate?.let { route ->
                            viewModel.navigate(route, action.keys, action.payload)
                        }
                        action.download?.let { route ->
                            viewModel.download(route, action.keys)
                        }
                    }
                }
            }

            Box(Modifier.fillMaxSize()) {
                when {
                    current.error != null -> ErrorScreen(
                        errorTitle = "This page couldn't be loaded",
                        errorMessage = current.error,
                        onRetry = viewModel::retry,
                        onChangeServer = viewModel::changeServer,
                        requestId = current.errorRequestId,
                    )

                    current.page != null -> ComponentRenderer(
                        component = current.page,
                        actions = actions,
                    )

                    current.loadingSlow -> BigLoadingScreen()

                    else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        SmallLoadingIndicator(message = "Waiting for the backend\u2026")
                    }
                }

                if (current.loading && current.page != null && current.error == null) {
                    LinearProgressIndicator(
                        Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth(),
                    )
                }

                SmallFloatingActionButton(
                    onClick = { showSettings = true },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp),
                ) {
                    Text("⚙")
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

        is UiState.Error -> ErrorScreen(
            errorTitle = current.title,
            errorMessage = current.message,
            onChangeServer = viewModel::changeServer,
            requestId = current.requestId,
        )
    }
    }
}
