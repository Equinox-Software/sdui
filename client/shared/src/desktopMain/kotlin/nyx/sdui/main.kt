package nyx.sdui

import androidx.compose.runtime.remember
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import nyx.sdui.ui.theme.SduiTheme

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "SDUI") {
        val services = remember { desktopAppServices() }
        val viewModel = remember {
            MainViewModel(services.repository, services.capabilities, services.serverSettings)
        }
        SduiTheme {
            SduiApp(viewModel)
        }
    }
}
