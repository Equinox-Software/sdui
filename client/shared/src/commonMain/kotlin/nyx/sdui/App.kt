package nyx.sdui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.setSingletonImageLoaderFactory
import nyx.sdui.image.createImageLoader
import nyx.sdui.components.base.CAction
import nyx.sdui.hardware.QrScanner
import nyx.sdui.screens.ErrorScreen
import nyx.sdui.screens.LoadingScreen
import nyx.sdui.screens.ServerSelectionScreen
import nyx.sdui.screens.SignInScreen
import nyx.sdui.ui.ComponentActions
import nyx.sdui.ui.ComponentRenderer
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
    val scope = rememberCoroutineScope()

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.CapabilityFinished ->
                    notify("${event.request.capability}: ${event.result.toPageValue()}")
            }
        }
    }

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
            BackHandler(enabled = current.backStack.isNotEmpty()) {
                viewModel.navigateBack()
            }
            val actions = remember(viewModel, notify) {
                object : ComponentActions {
                    override fun onPageDataChanged(id: String, value: String) =
                        viewModel.onPageDataChanged(id, value)

                    override fun pageValue(key: String): String? =
                        viewModel.pageData[key]?.toString()

                    override fun onAction(action: CAction) {
                        action.request?.let(viewModel::executeCapability)
                        action.click?.let { message -> notify("Click --- $message") }
                        action.navigate?.let { route ->
                            viewModel.navigate(route, action.keys, action.payload)
                        }
                    }
                }
            }

            when {
                current.error != null -> ErrorScreen(
                    errorTitle = "Loading page ${current.currentRoute} failed.",
                    errorMessage = current.error,
                    onRetry = viewModel::retry,
                    onChangeServer = viewModel::changeServer,
                )

                current.page != null -> ComponentRenderer(
                    component = current.page,
                    actions = actions,
                )

                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }

        is UiState.Error -> ErrorScreen(
            errorTitle = current.title,
            errorMessage = current.message,
            onChangeServer = viewModel::changeServer,
        )
    }
}
