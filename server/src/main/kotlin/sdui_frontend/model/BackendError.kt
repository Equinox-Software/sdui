package sdui_frontend.model

import io.ktor.http.HttpStatusCode
import kotlinx.serialization.Serializable

@Serializable
data class BackendError(
    val errorCode: Int,
    val message: String,
    /** Correlates this error with the server log line for the same request. */
    val requestId: String? = null,
) {
    companion object {
        /** Builds an error from an [HttpStatusCode], keeping the numeric code in the payload. */
        operator fun invoke(statusCode: HttpStatusCode, message: String, requestId: String? = null) =
            BackendError(statusCode.value, message, requestId)
    }
}
