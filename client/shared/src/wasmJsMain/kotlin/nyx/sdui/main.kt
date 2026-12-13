package nyx.sdui

import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document
import nyx.sdui.ui.theme.SduiTheme

fun main() {
    ComposeViewport(document.body!!) {
        val services = remember { webAppServices() }
        val viewModel = remember {
            MainViewModel(services.repository, services.capabilities, services.serverSettings)
        }
        SduiTheme {
            SduiApp(viewModel)
        }
    }
}
