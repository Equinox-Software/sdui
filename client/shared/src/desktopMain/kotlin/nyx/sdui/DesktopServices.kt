package nyx.sdui

import io.ktor.client.engine.cio.CIO
import nyx.sdui.hardware.CapabilityManager
import nyx.sdui.logging.FileLogExporter
import nyx.sdui.network.HttpSduiRepository
import nyx.sdui.network.PreferencesCredentialsStore
import nyx.sdui.network.PreferencesServerSettingsStore
import nyx.sdui.network.DesktopFileSaver
import nyx.sdui.network.createHttpClient

/** Desktop entry wiring: JDK preferences stores, CIO engine, no hardware engines. */
fun desktopAppServices(): AppServices {
    val client = createHttpClient(CIO.create())
    val settings = PreferencesServerSettingsStore()
    return AppServices(
        repository = HttpSduiRepository(client, PreferencesCredentialsStore(), settings),
        serverSettings = settings,
        capabilities = CapabilityManager(),
        httpClient = client,
        fileSaver = DesktopFileSaver(),
        logExporter = FileLogExporter(System.getProperty("user.home"), okio.FileSystem.SYSTEM),
    )
}
