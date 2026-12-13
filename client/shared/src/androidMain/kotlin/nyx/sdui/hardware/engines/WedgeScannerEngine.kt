package nyx.sdui.hardware.engines

import android.view.KeyEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import nyx.sdui.hardware.Capability
import nyx.sdui.hardware.CapabilityEngine
import nyx.sdui.hardware.CapabilityRequest
import nyx.sdui.hardware.CapabilityResult

/**
 * Scanner support for keyboard-wedge devices: Honeywell scan guns, generic HID or Bluetooth
 * scanners that type the barcode and press Enter. Feed hardware key events with [onKeyEvent]
 * while a scan is requested.
 */
class WedgeScannerEngine(
    private val hasHardwareScanner: () -> Boolean,
) : CapabilityEngine {

    override val capability = Capability.BARCODE_SCANNER

    private val buffer = StringBuilder()

    @Volatile
    private var pending: CompletableDeferred<String>? = null

    override fun isAvailable(): Boolean = hasHardwareScanner()

    override suspend fun execute(request: CapabilityRequest): CapabilityResult {
        val result = CompletableDeferred<String>()
        buffer.clear()
        pending = result
        return try {
            withTimeoutOrNull(SCAN_TIMEOUT_MS) { result.await() }
                ?.let { CapabilityResult.Success(it) }
                ?: CapabilityResult.Failure("Scan timed out")
        } finally {
            pending = null
        }
    }

    /** Returns true when the event was consumed as scanner input. */
    fun onKeyEvent(event: KeyEvent): Boolean {
        val target = pending ?: return false
        if (event.action != KeyEvent.ACTION_DOWN) return true
        if (event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            val value = buffer.toString()
            buffer.clear()
            if (value.isNotEmpty() && !target.isCompleted) target.complete(value)
            return true
        }
        val char = event.character()
        if (char == 0.toChar()) return false
        buffer.append(char)
        return true
    }

    /** Unicode character of the key, falling back to the keycode for plain letters and digits. */
    private fun KeyEvent.character(): Char {
        val unicode = unicodeChar
        if (unicode != 0 && !Character.isISOControl(unicode)) return unicode.toChar()
        return when (keyCode) {
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> '0' + (keyCode - KeyEvent.KEYCODE_0)
            in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> 'a' + (keyCode - KeyEvent.KEYCODE_A)
            KeyEvent.KEYCODE_SPACE -> ' '
            else -> 0.toChar()
        }
    }

    private companion object {
        const val SCAN_TIMEOUT_MS = 30_000L
    }
}
