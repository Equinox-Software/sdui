package nyx.sdui.hardware.engines

import android.view.KeyEvent
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import nyx.sdui.hardware.Capability
import nyx.sdui.hardware.CapabilityRequest
import nyx.sdui.hardware.CapabilityResult
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class WedgeScannerEngineTest {

    private val request = CapabilityRequest("scan", Capability.BARCODE_SCANNER)

    private fun key(code: Int) = KeyEvent(KeyEvent.ACTION_DOWN, code)

    @Test
    fun `typed characters followed by enter complete the scan`() = runTest {
        val engine = WedgeScannerEngine { true }
        val result = async { engine.execute(request) }
        testScheduler.runCurrent()

        listOf(KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_B, KeyEvent.KEYCODE_C).forEach {
            engine.onKeyEvent(key(it))
        }
        engine.onKeyEvent(key(KeyEvent.KEYCODE_ENTER))

        assertEquals(CapabilityResult.Success("abc"), result.await())
    }

    @Test
    fun `digits and shift state are collected`() = runTest {
        val engine = WedgeScannerEngine { true }
        val result = async { engine.execute(request) }
        testScheduler.runCurrent()

        engine.onKeyEvent(key(KeyEvent.KEYCODE_4))
        engine.onKeyEvent(key(KeyEvent.KEYCODE_2))
        engine.onKeyEvent(key(KeyEvent.KEYCODE_ENTER))

        assertEquals(CapabilityResult.Success("42"), result.await())
    }

    @Test
    fun `events are ignored while no scan is requested`() {
        val engine = WedgeScannerEngine { true }

        assertFalse(engine.onKeyEvent(key(KeyEvent.KEYCODE_A)))
    }

    @Test
    fun `scan times out without input`() = runTest {        val engine = WedgeScannerEngine { true }
        val result = async { engine.execute(request) }
        testScheduler.runCurrent()
        testScheduler.advanceTimeBy(31_000)

        assertEquals(CapabilityResult.Failure("Scan timed out"), result.await())
    }

    @Test
    fun `availability follows the hardware check`() {
        assertTrue(WedgeScannerEngine { true }.isAvailable())
        assertFalse(WedgeScannerEngine { false }.isAvailable())
    }
}
