package nyx.sdui.hardware

import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals

class CapabilityManagerTest {

    private class FakeEngine(
        override val capability: Capability,
        private val available: Boolean = true,
        private val result: CapabilityResult = CapabilityResult.Success("ok"),
        private val failure: Exception? = null,
        private val availabilityFailure: Exception? = null,
    ) : CapabilityEngine {
        var executed: CapabilityRequest? = null

        override fun isAvailable(): Boolean {
            availabilityFailure?.let { throw it }
            return available
        }

        override suspend fun execute(request: CapabilityRequest): CapabilityResult {
            executed = request
            failure?.let { throw it }
            return result
        }
    }

    @Test
    fun `routes a request to the matching engine`() = runTest {
        val nfc = FakeEngine(Capability.NFC, result = CapabilityResult.Success("tag"))
        val manager = CapabilityManager(listOf(nfc, FakeEngine(Capability.LOCATION)))

        val request = CapabilityRequest("scan", Capability.NFC)
        val result = manager.execute(request)

        assertEquals(CapabilityResult.Success("tag"), result)
        assertEquals(request, nfc.executed)
    }

    @Test
    fun `reports only available engines`() {
        val manager = CapabilityManager(
            listOf(
                FakeEngine(Capability.NFC),
                FakeEngine(Capability.CAMERA, available = false),
                FakeEngine(Capability.LOCATION),
            ),
        )

        assertEquals(listOf(Capability.NFC, Capability.LOCATION), manager.available())
        assertEquals(true, manager.isAvailable(Capability.NFC))
        assertEquals(false, manager.isAvailable(Capability.CAMERA))
        assertEquals(false, manager.isAvailable(Capability.PAYMENT))
    }

    @Test
    fun `request without engine is unsupported`() = runTest {
        val manager = CapabilityManager(emptyList())

        val result = manager.execute(CapabilityRequest("pay", Capability.PAYMENT))

        assertEquals(CapabilityResult.Unsupported("No engine for PAYMENT"), result)
    }

    @Test
    fun `request for unavailable engine is unsupported`() = runTest {
        val manager = CapabilityManager(listOf(FakeEngine(Capability.CAMERA, available = false)))

        val result = manager.execute(CapabilityRequest("photo", Capability.CAMERA))

        assertEquals(CapabilityResult.Unsupported("CAMERA is not available on this device"), result)
    }

    @Test
    fun `engine exception becomes a failure`() = runTest {
        val manager = CapabilityManager(
            listOf(FakeEngine(Capability.NFC, failure = IllegalStateException("reader broke"))),
        )

        val result = manager.execute(CapabilityRequest("scan", Capability.NFC))

        assertEquals(CapabilityResult.Failure("reader broke"), result)
    }

    @Test
    fun `a throwing availability check counts as unavailable`() {
        val manager = CapabilityManager(
            listOf(
                FakeEngine(Capability.NFC),
                FakeEngine(Capability.CAMERA, availabilityFailure = SecurityException("camera denied")),
            ),
        )

        assertEquals(listOf(Capability.NFC), manager.available())
        assertEquals(false, manager.isAvailable(Capability.CAMERA))
    }

    @Test
    fun `a throwing availability check becomes unsupported instead of crashing`() = runTest {
        val manager = CapabilityManager(
            listOf(FakeEngine(Capability.CAMERA, availabilityFailure = SecurityException("camera denied"))),
        )

        val result = manager.execute(CapabilityRequest("photo", Capability.CAMERA))

        assertEquals(CapabilityResult.Unsupported("CAMERA is not available on this device"), result)
    }

    @Test
    fun `results map to page values`() {
        assertEquals("42", CapabilityResult.Success("42").toPageValue())
        assertEquals("error: nope", CapabilityResult.Failure("nope").toPageValue())
        assertEquals("unsupported: missing", CapabilityResult.Unsupported("missing").toPageValue())
        assertEquals("cancelled", CapabilityResult.Cancelled.toPageValue())
    }

    @Test
    fun `request storage key prefers the result key`() {
        assertEquals("scan", CapabilityRequest("scan", Capability.NFC).storageKey)
        assertEquals("tag", CapabilityRequest("scan", Capability.NFC, resultKey = "tag").storageKey)
    }

    @Test
    fun `capability requests decode from the server contract`() {
        val json = """{"id":"scan","capability":"BARCODE_SCANNER","parameters":{"mode":"single"},"resultKey":"code"}"""
        val request = kotlinx.serialization.json.Json.decodeFromString<CapabilityRequest>(json)

        assertEquals("scan", request.id)
        assertEquals(Capability.BARCODE_SCANNER, request.capability)
        assertEquals("single", request.parameters["mode"])
        assertEquals("code", request.storageKey)
    }
}
