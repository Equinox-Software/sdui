package nyx.sdui.hardware.engines

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import kotlinx.serialization.json.Json
import nyx.sdui.hardware.Capability
import nyx.sdui.hardware.CapabilityEngine
import nyx.sdui.hardware.CapabilityRequest
import nyx.sdui.hardware.CapabilityResult

/** Lists bonded Bluetooth devices, or returns the adapter state when none are paired. */
class BluetoothEngine(private val context: Context) : CapabilityEngine {

    override val capability = Capability.BLUETOOTH

    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    override fun isAvailable(): Boolean = adapter != null

    @SuppressLint("MissingPermission")
    override suspend fun execute(request: CapabilityRequest): CapabilityResult {
        val adapter = adapter ?: return CapabilityResult.Unsupported("This device has no Bluetooth adapter")
        if (!adapter.isEnabled) return CapabilityResult.Failure("Bluetooth is disabled")
        return try {
            val devices = adapter.bondedDevices.map { device -> device.name ?: device.address }
            CapabilityResult.Success(Json.encodeToString(devices))
        } catch (e: SecurityException) {
            CapabilityResult.Failure("Bluetooth permission was not granted")
        }
    }
}
