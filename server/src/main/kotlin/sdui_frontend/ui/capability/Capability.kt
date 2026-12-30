package sdui_frontend.ui.capability

import kotlinx.serialization.Serializable

/** Hardware/software capabilities a client can execute on behalf of the server. */
enum class Capability {
    NFC,
    BLUETOOTH,
    LOCATION,
    CAMERA,
    BARCODE_SCANNER,
    PAYMENT,
}

/**
 * A server-requested capability invocation.
 *
 * The client executes [capability] with [parameters] and stores the result under
 * [resultKey] (defaulting to [id]) in its page data, so the next request to the
 * server carries the result back.
 */
@Serializable
data class CapabilityRequest(
    val id: String,
    val capability: Capability,
    val parameters: Map<String, String> = emptyMap(),
    val resultKey: String = "capability-${capability.name.lowercase()}",
)

/** Component data for a page that offers capability requests to the user. */
@Serializable
data class CapabilityInfo(
    val capability: Capability,
    val available: Boolean,
)
