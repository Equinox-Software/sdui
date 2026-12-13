package nyx.sdui.hardware.engines

import nyx.sdui.hardware.CapabilityEngine
import nyx.sdui.hardware.CapabilityRequest
import nyx.sdui.hardware.CapabilityResult

/**
 * Tries several engines for the same capability in order and returns the first real result.
 * Engines that are unavailable or answer [CapabilityResult.Unsupported] are skipped.
 */
class CompositeCapabilityEngine(
    private val engines: List<CapabilityEngine>,
) : CapabilityEngine {

    init {
        require(engines.isNotEmpty()) { "At least one engine is required" }
    }

    override val capability = engines.first().capability

    override fun isAvailable(): Boolean = engines.any { it.isAvailable() }

    override suspend fun execute(request: CapabilityRequest): CapabilityResult {
        require(request.capability == capability) {
            "This composite handles $capability, not ${request.capability}"
        }
        for (engine in engines.filter { it.isAvailable() }) {
            val result = engine.execute(request)
            if (result !is CapabilityResult.Unsupported) return result
        }
        return CapabilityResult.Unsupported("No engine for $capability is available")
    }
}
