package nyx.sdui.hardware.engines

import nyx.sdui.hardware.Capability
import nyx.sdui.hardware.CapabilityEngine
import nyx.sdui.hardware.CapabilityRequest
import nyx.sdui.hardware.CapabilityResult

/**
 * Adapter for a payment provider SDK (e.g. VR Payme). Implement [PaymentGateway] against the
 * provider's SDK and pass it in - the engine then exposes it to the server as PAYMENT.
 */
interface PaymentGateway {
    suspend fun charge(amount: String, currency: String): CapabilityResult
}

class PaymentEngine(private val gateway: PaymentGateway? = null) : CapabilityEngine {

    override val capability = Capability.PAYMENT

    override fun isAvailable(): Boolean = gateway != null

    override suspend fun execute(request: CapabilityRequest): CapabilityResult {
        val gateway = gateway ?: return CapabilityResult.Unsupported("No payment provider is configured")
        val amount = request.parameters["amount"]
            ?: return CapabilityResult.Failure("Missing amount parameter")
        return gateway.charge(amount, request.parameters["currency"] ?: "EUR")
    }
}
