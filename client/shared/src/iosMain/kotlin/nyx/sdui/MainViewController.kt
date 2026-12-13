package nyx.sdui

import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import nyx.sdui.ui.theme.SduiTheme
import platform.UIKit.UIViewController

@Suppress("FunctionName", "unused")
fun MainViewController(): UIViewController = ComposeUIViewController {
    val services = remember { iosAppServices() }
    val viewModel = remember {
        MainViewModel(services.repository, services.capabilities, services.serverSettings)
    }
    SduiTheme {
        SduiApp(viewModel)
    }
}
