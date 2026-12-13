package nyx.sdui.logging

import kotlin.test.Test
import kotlin.test.assertEquals

class PercentEncodeTest {

    @Test
    fun `keeps unreserved characters`() {
        assertEquals("abcXYZ019-_.!~*'()", percentEncode("abcXYZ019-_.!~*'()"))
    }

    @Test
    fun `encodes spaces, newlines and reserved characters`() {
        assertEquals("a%20b%0Ac%25", percentEncode("a b\nc%"))
    }

    @Test
    fun `encodes non ascii as utf-8 bytes`() {
        assertEquals("%C3%A4", percentEncode("ä"))
    }
}
