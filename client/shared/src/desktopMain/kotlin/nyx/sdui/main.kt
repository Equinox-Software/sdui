package nyx.sdui

import androidx.compose.runtime.remember
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application

fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "SDUI") {
        val services = remember { desktopAppServices() }
        val viewModel = remember {
            MainViewModel(services.repository, services.capabilities, services.serverSettings)
        }
        SduiApp(viewModel)
    }
}
