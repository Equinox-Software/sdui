package nyx.sdui.hardware.engines

import nyx.sdui.hardware.Capability
import nyx.sdui.hardware.CapabilityEngine
import nyx.sdui.hardware.CapabilityRequest
import nyx.sdui.hardware.CapabilityResult

/**
 * Barcode scanning through the camera UI. The actual scanning UI lives in the platform
 * entry point; this engine only bridges it into the capability system.
 */
class CameraScannerEngine(
    private val scan: suspend () -> String?,
) : CapabilityEngine {

    override val capability = Capability.BARCODE_SCANNER

    override fun isAvailable(): Boolean = true

    override suspend fun execute(request: CapabilityRequest): CapabilityResult =
        scan()?.let { CapabilityResult.Success(it) } ?: CapabilityResult.Cancelled
}
