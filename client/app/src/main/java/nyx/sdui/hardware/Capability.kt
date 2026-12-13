package nyx.sdui.hardware

import kotlinx.serialization.Serializable

/** Hardware/software capabilities the server can request from the client. */
@Serializable
enum class Capability {
    NFC,
    BLUETOOTH,
    LOCATION,
    CAMERA,
    BARCODE_SCANNER,
    PAYMENT,
}

/**
 * A server-requested capability invocation. Mirrors the JSON contract of the SDUI server's
 * `CapabilityRequest`: the result is stored under [resultKey] (or [id]) in the page data so the
 * next request to the server carries it back.
 */
@Serializable
data class CapabilityRequest(
    val id: String,
    val capability: Capability,
    val parameters: Map<String, String> = emptyMap(),
    val resultKey: String? = null,
) {
    val storageKey: String get() = resultKey ?: id
}

sealed interface CapabilityResult {
    data class Success(val value: String) : CapabilityResult
    data class Failure(val reason: String) : CapabilityResult
    data class Unsupported(val reason: String) : CapabilityResult
    data object Cancelled : CapabilityResult

    /** Plain value stored back into page data for the server. */
    fun toPageValue(): String = when (this) {
        is Success -> value
        is Failure -> "error: $reason"
        is Unsupported -> "unsupported: $reason"
        Cancelled -> "cancelled"
    }
}

/** One engine per capability; Android implementations live in [nyx.sdui.hardware.engines]. */
interface CapabilityEngine {
    val capability: Capability
    fun isAvailable(): Boolean
    suspend fun execute(request: CapabilityRequest): CapabilityResult
}
