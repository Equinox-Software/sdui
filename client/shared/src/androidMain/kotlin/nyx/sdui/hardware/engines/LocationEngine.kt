package nyx.sdui.hardware.engines

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import nyx.sdui.hardware.Capability
import nyx.sdui.hardware.CapabilityEngine
import nyx.sdui.hardware.CapabilityRequest
import nyx.sdui.hardware.CapabilityResult
import kotlin.coroutines.resume

/**
 * Requests a fresh GPS fix (falling back to the last known location) as "lat,lon".
 * [ensurePermissions] asks for the runtime permission right when the action runs
 * (the platform supplies it); without it the engine assumes it is granted.
 */
class LocationEngine(
    private val context: Context,
    private val ensurePermissions: suspend (List<String>) -> Boolean = { true },
) : CapabilityEngine {

    override val capability = Capability.LOCATION

    private val manager get() = context.getSystemService(LocationManager::class.java)

    override fun isAvailable(): Boolean = manager != null

    @SuppressLint("MissingPermission")
    override suspend fun execute(request: CapabilityRequest): CapabilityResult {
        val manager = manager ?: return CapabilityResult.Unsupported("This device has no location service")
        if (!ensurePermissions(listOf(Manifest.permission.ACCESS_FINE_LOCATION))) {
            return CapabilityResult.Failure("The location permission is required for this action")
        }
        return try {
            // Prefer a real fix provider; Criteria/getBestProvider are deprecated.
            val provider = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
                .firstOrNull { manager.isProviderEnabled(it) }
                ?: return CapabilityResult.Failure("No location provider is enabled")
            val location = withTimeoutOrNull(FIX_TIMEOUT_MS) { awaitLocation(manager, provider) }
                ?: manager.getLastKnownLocation(provider)
                ?: return CapabilityResult.Failure("Could not determine a location")
            CapabilityResult.Success("${location.latitude},${location.longitude}")
        } catch (e: SecurityException) {
            CapabilityResult.Failure("Location permission was not granted")
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun awaitLocation(manager: LocationManager, provider: String): Location =
        suspendCancellableCoroutine { continuation ->
            lateinit var listener: LocationListener
            listener = LocationListener { location ->
                manager.removeUpdates(listener)
                if (continuation.isActive) continuation.resume(location)
            }
            manager.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
            continuation.invokeOnCancellation { manager.removeUpdates(listener) }
        }

    private companion object {
        const val FIX_TIMEOUT_MS = 10_000L
    }
}
