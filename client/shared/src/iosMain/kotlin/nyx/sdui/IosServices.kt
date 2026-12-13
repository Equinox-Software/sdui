package nyx.sdui

import io.ktor.client.engine.darwin.Darwin
import nyx.sdui.hardware.CapabilityManager
import nyx.sdui.network.HttpSduiRepository
import nyx.sdui.network.UserDefaultsCredentialsStore
import nyx.sdui.network.UserDefaultsServerSettingsStore
import nyx.sdui.network.IosFileSaver
import nyx.sdui.network.createHttpClient

/** iOS entry wiring: NSUserDefaults stores, Darwin engine, no hardware engines. */
fun iosAppServices(): AppServices {
    val client = createHttpClient(Darwin.create())
    val settings = UserDefaultsServerSettingsStore()
    return AppServices(
        repository = HttpSduiRepository(client, UserDefaultsCredentialsStore(), settings),
        serverSettings = settings,
        capabilities = CapabilityManager(),
        httpClient = client,
        fileSaver = IosFileSaver(),
        logExporter = FileLogExporter(platform.Foundation.NSHomeDirectory() + "/Documents", okio.FileSystem.SYSTEM),
    )
}
