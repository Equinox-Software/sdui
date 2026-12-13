package nyx.sdui.hardware.engines

import nyx.sdui.hardware.Capability
import nyx.sdui.hardware.CapabilityEngine
import nyx.sdui.hardware.CapabilityRequest
import nyx.sdui.hardware.CapabilityResult

/**
 * Takes a photo through the platform camera and returns the saved file path.
 *
 * The actual launching lives in the Activity (activity result contracts must be registered before
 * the activity is started), so this engine only orchestrates [capturePhoto].
 */
class CameraEngine(
    private val hasCamera: () -> Boolean,
    private val capturePhoto: suspend () -> String?,
) : CapabilityEngine {

    override val capability = Capability.CAMERA

    override fun isAvailable(): Boolean = hasCamera()

    override suspend fun execute(request: CapabilityRequest): CapabilityResult {
        val path = capturePhoto() ?: return CapabilityResult.Cancelled
        return CapabilityResult.Success(path)
    }
}
