package nyx.sdui.hardware.engines

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import nyx.sdui.hardware.Capability
import nyx.sdui.hardware.CapabilityEngine
import nyx.sdui.hardware.CapabilityRequest
import nyx.sdui.hardware.CapabilityResult

/**
 * Triggers the Zebra DataWedge scanner and waits for the scanned barcode.
 *
 * Requires a DataWedge profile that outputs scan data with the [SCAN_ACTION] intent action
 * and `com.symbol.datawedge.data_string` as string extra.
 */
class ZebraScannerEngine(private val context: Context) : CapabilityEngine {

    override val capability = Capability.BARCODE_SCANNER

    override fun isAvailable(): Boolean = hasDataWedge() || isZebraDevice()

    override suspend fun execute(request: CapabilityRequest): CapabilityResult {
        if (!isAvailable()) {
            return CapabilityResult.Unsupported("No Zebra DataWedge scanner available")
        }
        val scanned = CompletableDeferred<String>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val data = intent?.getStringExtra(DATAWEDGE_DATA) ?: return
                if (!scanned.isCompleted) scanned.complete(data)
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(SCAN_ACTION),
            ContextCompat.RECEIVER_EXPORTED,
        )
        return try {
            sendScanTrigger("START_SCANNING")
            val barcode = withTimeoutOrNull(SCAN_TIMEOUT_MS) { scanned.await() }
            if (barcode != null) CapabilityResult.Success(barcode) else CapabilityResult.Failure("Scan timed out")
        } finally {
            sendScanTrigger("STOP_SCANNING")
            context.unregisterReceiver(receiver)
        }
    }

    private fun sendScanTrigger(command: String) {
        context.sendBroadcast(
            Intent().apply {
                action = DATAWEDGE_ACTION
                putExtra(SOFT_SCAN_TRIGGER, command)
            },
        )
    }

    @Suppress("DEPRECATION")
    private fun hasDataWedge(): Boolean =
        runCatching { context.packageManager.getPackageInfo(DATAWEDGE_PACKAGE, 0) }.isSuccess

    private fun isZebraDevice(): Boolean =
        Build.MANUFACTURER.equals("Zebra Technologies", ignoreCase = true) ||
            Build.MANUFACTURER.equals("Zebra", ignoreCase = true)

    companion object {
        /** Configure this action as intent output in the DataWedge profile. */
        const val SCAN_ACTION = "nyx.sdui.SCAN"
        const val DATAWEDGE_ACTION = "com.symbol.datawedge.api.ACTION"
        const val SOFT_SCAN_TRIGGER = "com.symbol.datawedge.api.SOFT_SCAN_TRIGGER"
        const val DATAWEDGE_DATA = "com.symbol.datawedge.data_string"
        private const val DATAWEDGE_PACKAGE = "com.symbol.datawedge"
        private const val SCAN_TIMEOUT_MS = 30_000L
    }
}
