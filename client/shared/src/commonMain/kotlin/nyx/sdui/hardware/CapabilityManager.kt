package nyx.sdui.hardware

/** Routes capability requests from the server to the matching engine. */
class CapabilityManager(engines: List<CapabilityEngine> = emptyList()) {

    private val engines = engines.associateBy { it.capability }

    /**
     * Engines whose availability check throws (a missing permission, a broken
     * device service) count as unavailable instead of taking the app down.
     */
    fun available(): List<Capability> =
        engines.values.filter { isAvailable(it) }.map { it.capability }.sortedBy { it.ordinal }

    fun isAvailable(capability: Capability): Boolean =
        engines[capability]?.let(::isAvailable) == true

    private fun isAvailable(engine: CapabilityEngine): Boolean =
        runCatching { engine.isAvailable() }.getOrDefault(false)

    suspend fun execute(request: CapabilityRequest): CapabilityResult {
        val engine = engines[request.capability]
            ?: return CapabilityResult.Unsupported("No engine for ${request.capability}")
        if (!isAvailable(engine)) {
            return CapabilityResult.Unsupported("${request.capability} is not available on this device")
        }
        return runCatching { engine.execute(request) }
            .getOrElse { CapabilityResult.Failure(it.message ?: "Capability execution failed") }
    }
}
