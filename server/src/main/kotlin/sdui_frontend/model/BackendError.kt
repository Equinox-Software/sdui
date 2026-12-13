package sdui_frontend.model

import io.ktor.http.HttpStatusCode
import kotlinx.serialization.Serializable

@Serializable
data class BackendError(val errorCode: Int, val message: String) {
    companion object {
        /** Builds an error from an [HttpStatusCode], keeping the numeric code in the payload. */
        operator fun invoke(statusCode: HttpStatusCode, message: String) =
            BackendError(statusCode.value, message)
    }
}
