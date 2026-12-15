package nyx.sdui.hardware.engines

import android.Manifest
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import nyx.sdui.hardware.Capability
import nyx.sdui.hardware.CapabilityRequest
import nyx.sdui.hardware.CapabilityResult
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/** Capabilities ask for their runtime permission at action time, not only at start. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PermissionAwareEnginesTest {

    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `location asks for the fine permission before using the service`() = runTest {
        var asked: List<String>? = null
        val engine = LocationEngine(context) { permissions ->
            asked = permissions
            false
        }

        val result = engine.execute(CapabilityRequest("loc", Capability.LOCATION))

        assertEquals(listOf(Manifest.permission.ACCESS_FINE_LOCATION), asked)
        assertEquals(CapabilityResult.Failure("The location permission is required for this action"), result)
    }

    @Test
    fun `bluetooth asks for the connect permission before using the adapter`() = runTest {
        var asked: List<String>? = null
        val engine = BluetoothEngine(context) { permissions ->
            asked = permissions
            false
        }

        val result = engine.execute(CapabilityRequest("bt", Capability.BLUETOOTH))

        // The Robolectric device has a Bluetooth adapter, so the permission ask
        // happens before any adapter call.
        assertEquals(CapabilityResult.Failure("The Bluetooth permission is required for this action"), result)
        assertEquals(
            listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN),
            asked,
        )
    }
}
