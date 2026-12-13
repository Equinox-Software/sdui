package nyx.sdui.hardware.engines

import kotlinx.coroutines.test.runTest
import nyx.sdui.hardware.Capability
import nyx.sdui.hardware.CapabilityRequest
import nyx.sdui.hardware.CapabilityResult
import org.junit.Test
import kotlin.test.assertEquals

class VrPaymeGatewayTest {

    private fun gateway(
        outcome: PaymentOutcome = PaymentOutcome.Approved("ref-1"),
        installed: Boolean = true,
    ) = VrPaymeGateway(
        launcher = PaymentLauncher { outcome },
        isInstalled = { installed },
    )

    @Test
    fun `approved payment returns the reference`() = runTest {
        assertEquals(CapabilityResult.Success("ref-1"), gateway().charge("12.50", "EUR"))
    }

    @Test
    fun `approved payment without reference still succeeds`() = runTest {
        assertEquals(
            CapabilityResult.Success("approved"),
            gateway(PaymentOutcome.Approved(null)).charge("5", "EUR"),
        )
    }

    @Test
    fun `declined payment is a failure`() = runTest {
        assertEquals(
            CapabilityResult.Failure("Payment declined: insufficient funds"),
            gateway(PaymentOutcome.Declined("insufficient funds")).charge("12.50", "EUR"),
        )
    }

    @Test
    fun `cancelled payment is cancelled`() = runTest {
        assertEquals(CapabilityResult.Cancelled, gateway(PaymentOutcome.Cancelled).charge("12.50", "EUR"))
    }

    @Test
    fun `payment is unsupported when the volksbank app is missing`() = runTest {
        assertEquals(
            CapabilityResult.Unsupported("The Volksbank VR Payme app is not installed"),
            gateway(installed = false).charge("12.50", "EUR"),
        )
    }

    @Test
    fun `payment engine rejects a missing amount`() = runTest {
        val engine = PaymentEngine(gateway = gateway())

        val result = engine.execute(CapabilityRequest("pay", Capability.PAYMENT))

        assertEquals(CapabilityResult.Failure("Missing amount parameter"), result)
    }

    @Test
    fun `payment engine forwards parameters to the gateway`() = runTest {
        val engine = PaymentEngine(gateway = gateway())

        val result = engine.execute(
            CapabilityRequest(
                "pay",
                Capability.PAYMENT,
                parameters = mapOf("amount" to "3.50", "currency" to "CHF"),
            ),
        )

        assertEquals(CapabilityResult.Success("ref-1"), result)
    }
}
