package nyx.sdui

/** SDUI protocol versions. The server mirrors these constants in its own SduiVersion. */
object SduiVersion {
    const val CLIENT_API = 2
    const val CLIENT_VERSION_HEADER = "X-SDUI-Client-Version"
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
