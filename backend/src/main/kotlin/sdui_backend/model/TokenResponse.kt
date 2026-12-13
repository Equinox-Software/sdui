package sdui_backend.model

import kotlinx.serialization.Serializable

/** Login response: the signed token plus the roles it carries. */
@Serializable
data class TokenResponse(
    val token: String,
    val roles: List<String> = emptyList(),
    /** Server-issued token expiry (epoch millis); 0 = unknown (older backends). */
    val validUntil: Long = 0,
)
