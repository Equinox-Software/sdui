package nyx.sdui

/**
 * SDUI protocol versions. The server mirrors these constants in its own SduiVersion.
 * Must match the server's API version; the server rejects older apps with a
 * 426 naming both versions instead of silently serving half-broken pages.
 */
object SduiVersion {
    const val CLIENT_API = 3
    const val CLIENT_VERSION_HEADER = "X-SDUI-Client-Version"

    /** Window size class this app currently shows ("compact"/"medium"/"expanded"); sent so the server can adapt layouts. */
    const val VIEWPORT_HEADER = "X-SDUI-Viewport"
}

/** Raised when the server rejects this app's API version. */
class VersionMismatchException(
    val serverApi: Int,
    val clientApi: Int,
    message: String,
    val requestId: String? = null,
) : Exception(message)

@kotlinx.serialization.Serializable
data class VersionMismatchPayload(
    val serverVersion: String = "",
    val serverApi: Int = 0,
    val clientApi: Int = 0,
    val message: String = "",
    val requestId: String? = null,
)
