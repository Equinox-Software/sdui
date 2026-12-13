package nyx.sdui

import io.ktor.client.HttpClient
import nyx.sdui.hardware.CapabilityManager
import nyx.sdui.logging.LogExporter
import nyx.sdui.network.FileSaver
import nyx.sdui.network.ServerSettingsStore
import nyx.sdui.network.SduiRepository

/**
 * Everything a platform entry point has to provide to run the app:
 * networking, persistence and hardware engines.
 */
class AppServices(
    val repository: SduiRepository,
    val serverSettings: ServerSettingsStore,
    val capabilities: CapabilityManager,
    val httpClient: HttpClient,
    val logExporter: LogExporter = LogExporter { "Log export is not available on this platform." },
    val fileSaver: FileSaver = FileSaver { fileName, _, _ -> "Saving $fileName is not supported on this platform." },
)
