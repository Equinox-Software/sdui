package nyx.sdui.model

import kotlinx.serialization.Serializable

@Serializable
data class BackendError(
    val errorCode: Int,
    val message: String,
    /** Correlates this error with the server log line for the same request. */
    val requestId: String? = null,
)
