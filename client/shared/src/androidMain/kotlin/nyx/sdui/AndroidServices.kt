package nyx.sdui

import android.content.Context
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import nyx.sdui.hardware.CapabilityManager
import nyx.sdui.network.EncryptedCredentialsStore
import nyx.sdui.network.EncryptedServerSettingsStore
import nyx.sdui.network.HttpSduiRepository
import nyx.sdui.logging.FileLogExporter
import nyx.sdui.network.AndroidFileSaver
import nyx.sdui.network.createHttpClient

/** Android entry wiring: encrypted stores, CIO engine and the hardware engines. */
fun androidAppServices(
    context: Context,
    capabilities: CapabilityManager,
    engine: HttpClientEngine = CIO.create(),
): AppServices {
    val settings = EncryptedServerSettingsStore(context)
    val client = createHttpClient(engine)
    return AppServices(
        repository = HttpSduiRepository(client, EncryptedCredentialsStore(context), settings),
        serverSettings = settings,
        capabilities = capabilities,
        httpClient = client,
        fileSaver = AndroidFileSaver(context),
        // App-private storage: exported logs can hold request details and must
        // not sit in a world-readable location.
        logExporter = FileLogExporter(context.filesDir.absolutePath, okio.FileSystem.SYSTEM),
    )
}
