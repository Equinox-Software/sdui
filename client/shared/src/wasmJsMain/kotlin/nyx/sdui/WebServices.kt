package nyx.sdui

import io.ktor.client.engine.js.Js
import nyx.sdui.hardware.CapabilityManager
import nyx.sdui.logging.BrowserLogExporter
import nyx.sdui.network.HttpSduiRepository
import nyx.sdui.network.LocalStorageCredentialsStore
import nyx.sdui.network.LocalStorageServerSettingsStore
import nyx.sdui.network.BrowserFileSaver
import nyx.sdui.network.createHttpClient

/** Web entry wiring: localStorage stores, JS engine, no hardware engines. */
fun webAppServices(): AppServices {
    val client = createHttpClient(Js.create())
    val settings = LocalStorageServerSettingsStore()
    return AppServices(
        repository = HttpSduiRepository(client, LocalStorageCredentialsStore(), settings),
        serverSettings = settings,
        capabilities = CapabilityManager(),
        httpClient = client,
        fileSaver = BrowserFileSaver(),
        logExporter = BrowserLogExporter(),
    )
}
