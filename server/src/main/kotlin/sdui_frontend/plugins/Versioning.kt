package sdui_frontend.plugins

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.response.respond
import kotlinx.serialization.Serializable

/**
 * SDUI protocol versions. The client mirrors these constants in its own SduiVersion.
 *
 * API 3 loads content with POST (browsers forbid bodies on GET), so apps below
 * API 3 are rejected outright instead of being kept alive with fallbacks:
 * app and server API versions must match.
 */
object SduiVersion {
    const val SERVER = "2026.12.2"
    const val API = 3
    const val MIN_CLIENT_API = 3
    const val CLIENT_VERSION_HEADER = "X-SDUI-Client-Version"

    /** Window size class the client currently shows ("compact"/"medium"/"expanded"); see ui.viewport.ViewportBucket. */
    const val VIEWPORT_HEADER = "X-SDUI-Viewport"
}

@Serializable
data class ServerVersion(val server: String, val api: Int, val minClient: Int)

@Serializable
data class VersionMismatch(
    val serverVersion: String,
    val serverApi: Int,
    val clientApi: Int,
    val message: String,
    val requestId: String? = null,
)

/**
 * Rejects requests from clients with an incompatible API version and tells them
 * both versions, so the app can show why things would fail.
 */
suspend fun ApplicationCall.checkClientVersion(): Boolean {
    val clientApi = request.headers[SduiVersion.CLIENT_VERSION_HEADER]?.toIntOrNull() ?: return true
    if (clientApi >= SduiVersion.MIN_CLIENT_API) return true

    respond(
        HttpStatusCode.UpgradeRequired,
        VersionMismatch(
            serverVersion = SduiVersion.SERVER,
            serverApi = SduiVersion.API,
            clientApi = clientApi,
            message = "This app version ($clientApi) doesn't match the server version " +
                "(${SduiVersion.API}, server ${SduiVersion.SERVER}). " +
                "Please update the app so everything works as expected.",
            requestId = response.headers[HttpHeaders.XRequestId],
        ),
    )
    return false
}

fun ApplicationCallPipeline.installVersionCheck() {
    // Setup runs before routing, so incompatible clients never reach a route.
    intercept(ApplicationCallPipeline.Setup) {
        if (!call.checkClientVersion()) finish()
    }
}
