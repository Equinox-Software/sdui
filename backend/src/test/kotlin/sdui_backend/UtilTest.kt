package sdui_backend

import sdui_backend.util.get
import sdui_backend.util.set
import sdui_backend.util.withoutWhitespaces
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UtilTest {

    @Test
    fun `withoutWhitespaces strips every whitespace character`() {
        assertEquals("abc", " a b\tc\n".withoutWhitespaces)
        assertEquals("", "   ".withoutWhitespaces)
    }

    @Test
    fun `pair keyed map supports get and set operators`() {
        val map = mutableMapOf<Pair<String, Int>, String>()

        map["a", 1] = "x"

        assertEquals("x", map["a", 1])
        assertNull(map["a", 2])
        assertEquals(mapOf(("a" to 1) to "x"), map)
    }
}
