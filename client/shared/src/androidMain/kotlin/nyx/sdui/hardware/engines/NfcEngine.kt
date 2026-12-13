package nyx.sdui.hardware.engines

import android.app.Activity
import android.nfc.NfcAdapter
import kotlinx.coroutines.suspendCancellableCoroutine
import nyx.sdui.hardware.Capability
import nyx.sdui.hardware.CapabilityEngine
import nyx.sdui.hardware.CapabilityRequest
import nyx.sdui.hardware.CapabilityResult
import kotlin.coroutines.resume

/** Reads one NFC tag and returns its id as hex. */
class NfcEngine(private val activity: Activity) : CapabilityEngine {

    override val capability = Capability.NFC

    private val adapter: NfcAdapter? get() = NfcAdapter.getDefaultAdapter(activity)

    override fun isAvailable(): Boolean = adapter != null

    override suspend fun execute(request: CapabilityRequest): CapabilityResult {
        val adapter = adapter ?: return CapabilityResult.Unsupported("This device has no NFC adapter")
        if (!adapter.isEnabled) return CapabilityResult.Failure("NFC is disabled in the system settings")

        return suspendCancellableCoroutine { continuation ->
            val callback = NfcAdapter.ReaderCallback { tag ->
                if (continuation.isActive) {
                    adapter.disableReaderMode(activity)
                    continuation.resume(CapabilityResult.Success(tag.id.toHexString()))
                }
            }
            adapter.enableReaderMode(
                activity,
                callback,
                NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
                    NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V or
                    NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS,
                null,
            )
            continuation.invokeOnCancellation { adapter.disableReaderMode(activity) }
        }
    }
}

private fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it) }
