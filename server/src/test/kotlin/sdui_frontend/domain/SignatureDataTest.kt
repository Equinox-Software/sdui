package sdui_frontend.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SignatureDataTest {

    @Test
    fun `parses a valid signature`() {
        val data = SignatureData.parseOrNull(
            """{"width":300,"height":150,"strokes":[[{"x":0.1,"y":0.2},{"x":0.5,"y":0.5}]]}""",
        )

        assertEquals(300, data?.width)
        assertEquals(1, data?.strokes?.size)
        assertFalse(data!!.isEmpty)
    }

    @Test
    fun `rejects unusable input`() {
        assertNull(SignatureData.parseOrNull(null))
        assertNull(SignatureData.parseOrNull(""))
        assertNull(SignatureData.parseOrNull("nope"))
        assertNull(SignatureData.parseOrNull("""{"width":0,"height":150,"strokes":[]}"""))
        assertNull(SignatureData.parseOrNull("""{"width":300,"height":150,"strokes":[[{"x":1.5,"y":0.2},{"x":0.5,"y":0.5}]]}"""))
    }

    @Test
    fun `rejects oversized signatures`() {
        val points = (0..SignatureData.MAX_POINTS).joinToString(",") { """{"x":0.5,"y":0.5}""" }
        val json = """{"width":300,"height":150,"strokes":[[$points]]}"""

        assertNull(SignatureData.parseOrNull(json))
    }

    @Test
    fun `single-point strokes are empty`() {
        val data = SignatureData.parseOrNull("""{"width":300,"height":150,"strokes":[[{"x":0.1,"y":0.2}]]}""")

        assertTrue(data!!.isEmpty)
    }
}
