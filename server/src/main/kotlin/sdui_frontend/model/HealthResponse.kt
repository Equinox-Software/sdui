package sdui_frontend.model

import kotlinx.serialization.Serializable

/**
 * Answer of the unauthenticated /health endpoint. Load balancers only need the
 * 200, humans use the fields to see which instance is behind the address.
 */
@Serializable
data class HealthResponse(
    val status: String = "ok",
    val instance: String,
    val server: String,
    val api: Int,
)
