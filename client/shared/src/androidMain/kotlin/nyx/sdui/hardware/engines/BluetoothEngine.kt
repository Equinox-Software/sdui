package nyx.sdui.hardware.engines

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.Build
import kotlinx.serialization.json.Json
import nyx.sdui.hardware.Capability
import nyx.sdui.hardware.CapabilityEngine
import nyx.sdui.hardware.CapabilityRequest
import nyx.sdui.hardware.CapabilityResult

/**
 * Lists bonded Bluetooth devices, or returns the adapter state when none are paired.
 * [ensurePermissions] asks for the runtime permissions right when the action runs
 * (the platform supplies it); without it the engine assumes they are granted.
 */
class BluetoothEngine(
    private val context: Context,
    private val ensurePermissions: suspend (List<String>) -> Boolean = { true },
) : CapabilityEngine {

    override val capability = Capability.BLUETOOTH

    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    override fun isAvailable(): Boolean = adapter != null

    @SuppressLint("MissingPermission")
    override suspend fun execute(request: CapabilityRequest): CapabilityResult {
        val adapter = adapter ?: return CapabilityResult.Unsupported("This device has no Bluetooth adapter")
        val needed = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_CONNECT)
                add(Manifest.permission.BLUETOOTH_SCAN)
            }
        }
        if (needed.isNotEmpty() && !ensurePermissions(needed)) {
            return CapabilityResult.Failure("The Bluetooth permission is required for this action")
        }
        if (!adapter.isEnabled) return CapabilityResult.Failure("Bluetooth is disabled")
        return try {
            val devices = adapter.bondedDevices.map { device -> device.name ?: device.address }
            CapabilityResult.Success(Json.encodeToString(devices))
        } catch (e: SecurityException) {
            CapabilityResult.Failure("Bluetooth permission was not granted")
        }
    }
}
