package nyx.sdui.hardware.engines

import kotlinx.coroutines.test.runTest
import nyx.sdui.hardware.Capability
import nyx.sdui.hardware.CapabilityEngine
import nyx.sdui.hardware.CapabilityRequest
import nyx.sdui.hardware.CapabilityResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CompositeCapabilityEngineTest {

    private class FakeEngine(
        override val capability: Capability,
        private val available: Boolean,
        private val result: CapabilityResult,
    ) : CapabilityEngine {
        var calls = 0
        override fun isAvailable() = available
        override suspend fun execute(request: CapabilityRequest): CapabilityResult {
            calls++
            return result
        }
    }

    private val request = CapabilityRequest("scan", Capability.BARCODE_SCANNER)

    @Test
    fun `returns the first real result`() = runTest {
        val first = FakeEngine(Capability.BARCODE_SCANNER, available = true, result = CapabilityResult.Success("first"))
        val second = FakeEngine(Capability.BARCODE_SCANNER, available = true, result = CapabilityResult.Success("second"))

        assertEquals(CapabilityResult.Success("first"), CompositeCapabilityEngine(listOf(first, second)).execute(request))
        assertEquals(1, first.calls)
        assertEquals(0, second.calls)
    }

    @Test
    fun `skips unavailable and unsupported engines`() = runTest {
        val unavailable = FakeEngine(Capability.BARCODE_SCANNER, available = false, result = CapabilityResult.Success("no"))
        val unsupported = FakeEngine(Capability.BARCODE_SCANNER, available = true, result = CapabilityResult.Unsupported("nope"))
        val working = FakeEngine(Capability.BARCODE_SCANNER, available = true, result = CapabilityResult.Success("camera"))

        val result = CompositeCapabilityEngine(listOf(unavailable, unsupported, working)).execute(request)

        assertEquals(CapabilityResult.Success("camera"), result)
        assertEquals(0, unavailable.calls)
        assertEquals(1, unsupported.calls)
        assertEquals(1, working.calls)
    }

    @Test
    fun `all engines unsupported yields unsupported`() = runTest {
        val engines = listOf(
            FakeEngine(Capability.BARCODE_SCANNER, available = true, result = CapabilityResult.Unsupported("a")),
            FakeEngine(Capability.BARCODE_SCANNER, available = true, result = CapabilityResult.Unsupported("b")),
        )

        assertEquals(
            CapabilityResult.Unsupported("No engine for BARCODE_SCANNER is available"),
            CompositeCapabilityEngine(engines).execute(request),
        )
    }

    @Test
    fun `failures are returned instead of trying the next engine`() = runTest {
        val failing = FakeEngine(Capability.BARCODE_SCANNER, available = true, result = CapabilityResult.Failure("broken"))
        val next = FakeEngine(Capability.BARCODE_SCANNER, available = true, result = CapabilityResult.Success("next"))

        assertEquals(CapabilityResult.Failure("broken"), CompositeCapabilityEngine(listOf(failing, next)).execute(request))
        assertEquals(0, next.calls)
    }

    @Test
    fun `requires engines and matching capability`() = runTest {
        assertFailsWith<IllegalArgumentException> { CompositeCapabilityEngine(emptyList()) }

        val composite = CompositeCapabilityEngine(
            listOf(FakeEngine(Capability.BARCODE_SCANNER, available = true, result = CapabilityResult.Success("x"))),
        )
        assertFailsWith<IllegalArgumentException> {
            composite.execute(CapabilityRequest("nfc", Capability.NFC))
        }
    }
}
