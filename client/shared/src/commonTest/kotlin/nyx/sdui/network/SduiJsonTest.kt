package nyx.sdui.network

import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals

class SduiJsonTest {

    @Serializable
    private data class Payload(val id: String, val count: Int = 0)

    @Test
    fun `unknown server fields never crash an old client`() {
        val payload = sduiJson.decodeFromString<Payload>("""{"id":"a","count":2,"futureField":{"x":1}}""")
        assertEquals(Payload("a", 2), payload)
    }

    @Test
    fun `lenient parsing accepts unquoted keys`() {
        val payload = sduiJson.decodeFromString<Payload>("""{id:"a",count:1}""")
        assertEquals(Payload("a", 1), payload)
    }

    @Test
    fun `missing optional fields use their defaults`() {
        assertEquals(Payload("a", 0), sduiJson.decodeFromString<Payload>("""{"id":"a"}"""))
    }

    @Test
    fun `outgoing json is compact`() {
        val encoded = sduiJson.encodeToString(Payload("abc", 7))
        assertEquals("""{"id":"abc","count":7}""", encoded)
        assertEquals(-1, encoded.indexOf('\n'))
    }

    @Test
    fun `encoding and decoding round trips`() {
        val payload = Payload("abc", 7)
        assertEquals(payload, sduiJson.decodeFromString(sduiJson.encodeToString(payload)))
    }
}
