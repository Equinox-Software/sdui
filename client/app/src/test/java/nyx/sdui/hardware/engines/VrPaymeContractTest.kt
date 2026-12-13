package nyx.sdui.hardware.engines

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VrPaymeContractTest {

    @Test
    fun `payment intent carries amount currency and reference`() {
        val intent = VrPaymeContract.paymentIntent(PaymentRequest("9.99", "EUR", "order-7"))

        assertEquals(VrPaymeContract.ACTION, intent.action)
        assertEquals("9.99", intent.getStringExtra(VrPaymeContract.EXTRA_AMOUNT))
        assertEquals("EUR", intent.getStringExtra(VrPaymeContract.EXTRA_CURRENCY))
        assertEquals("order-7", intent.getStringExtra(VrPaymeContract.EXTRA_REFERENCE))
    }

    @Test
    fun `vr payme is not installed on a plain test device`() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()

        assertEquals(false, isVrPaymeInstalled(context))
    }
}
