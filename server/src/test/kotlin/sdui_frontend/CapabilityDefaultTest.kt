package sdui_frontend

import sdui_frontend.ui.action.CAction
import sdui_frontend.ui.capability.Capability
import sdui_frontend.ui.capability.CapabilityRequest
import sdui_frontend.ui.dsl.requestCapability
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class CapabilityDefaultTest {

    @Test
    fun `capability requests always carry a default result key`() {
        val direct = CapabilityRequest("nfc", Capability.NFC)
        assertEquals("capability-nfc", direct.resultKey)
        val action = CAction().apply { requestCapability(Capability.PAYMENT) }
        assertEquals("capability-payment", assertNotNull(action.request).resultKey)
    }
}
