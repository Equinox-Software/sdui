package nyx.sdui.hardware.engines

import android.content.Context
import android.content.Intent
import nyx.sdui.hardware.CapabilityResult

/** A payment the server asked the client to perform. */
data class PaymentRequest(
    val amount: String,
    val currency: String,
    val reference: String? = null,
)

sealed interface PaymentOutcome {
    data class Approved(val reference: String?) : PaymentOutcome
    data class Declined(val reason: String) : PaymentOutcome
    data object Cancelled : PaymentOutcome
}

/** Launches the payment app and awaits its result (implemented by the Activity). */
fun interface PaymentLauncher {
    suspend fun launch(request: PaymentRequest): PaymentOutcome
}

/**
 * Payment through the Volksbank VR Payme app.
 *
 * VR Payme has no in-process SDK: it is an app-to-app interface, so the Volksbank app must be
 * installed on the device and is started with an Intent. The exact intent contract lives in
 * [VrPaymeContract] - adjust those constants to the values documented by Volksbank.
 */
class VrPaymeGateway(
    private val launcher: PaymentLauncher,
    private val isInstalled: () -> Boolean,
) : PaymentGateway {

    constructor(context: Context, launcher: PaymentLauncher) : this(
        launcher = launcher,
        isInstalled = { isVrPaymeInstalled(context) },
    )

    override suspend fun charge(amount: String, currency: String): CapabilityResult {
        if (!isInstalled()) {
            return CapabilityResult.Unsupported("The Volksbank VR Payme app is not installed")
        }
        return when (val outcome = launcher.launch(PaymentRequest(amount, currency))) {
            is PaymentOutcome.Approved -> CapabilityResult.Success(outcome.reference ?: "approved")
            is PaymentOutcome.Declined -> CapabilityResult.Failure("Payment declined: ${outcome.reason}")
            PaymentOutcome.Cancelled -> CapabilityResult.Cancelled
        }
    }
}

/** Intent contract of the Volksbank VR Payme app. */
object VrPaymeContract {
    /** Package names the Volksbank payment app may be installed under. */
    val PACKAGES = listOf("de.volksbank.vrpayme", "de.vrbank.vrpayme")

    const val ACTION = "de.volksbank.vrpayme.action.PAYMENT"
    const val EXTRA_AMOUNT = "amount"
    const val EXTRA_CURRENCY = "currency"
    const val EXTRA_REFERENCE = "reference"
    const val EXTRA_RESULT_REFERENCE = "paymentReference"
    const val EXTRA_RESULT_REASON = "reason"

    fun paymentIntent(request: PaymentRequest) = Intent(ACTION).apply {
        putExtra(EXTRA_AMOUNT, request.amount)
        putExtra(EXTRA_CURRENCY, request.currency)
        request.reference?.let { putExtra(EXTRA_REFERENCE, it) }
    }
}

@Suppress("DEPRECATION")
fun isVrPaymeInstalled(context: Context): Boolean = VrPaymeContract.PACKAGES.any { packageName ->
    runCatching {
        // The flags overload works on every supported API level (24+).
        context.packageManager.getPackageInfo(packageName, 0)
    }.isSuccess
}
