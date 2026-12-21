package nyx.sdui.ui

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import nyx.sdui.components.base.Component
import nyx.sdui.components.base.ComponentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ComponentDataTest {

    private fun component(data: kotlinx.serialization.json.JsonElement?) =
        Component(id = "c1", type = ComponentType.TEXT, data = data)

    @Serializable
    private data class Config(val title: String, val count: Int = 0)

    @Test
    fun `string data reads text and empties nulls`() {
        assertEquals("", component(null).stringData())
        assertEquals("", component(JsonNull).stringData())
        assertEquals("hello", component(JsonPrimitive("hello")).stringData())
        assertEquals("42", component(JsonPrimitive(42)).stringData())
        assertEquals("true", component(JsonPrimitive(true)).stringData())
    }

    @Test
    fun `string data keeps structured payloads as json`() {
        val data = JsonObject(mapOf("a" to JsonPrimitive(1)))
        assertEquals("""{"a":1}""", component(data).stringData())
    }

    @Test
    fun `float data parses and falls back`() {
        assertEquals(1.5f, component(JsonPrimitive("1.5")).floatData())
        assertEquals(2f, component(JsonPrimitive(2)).floatData())
        assertEquals(0f, component(null).floatData())
        assertEquals(0.25f, component(JsonPrimitive("nope")).floatData(default = 0.25f))
    }

    @Test
    fun `int data parses and falls back`() {
        assertEquals(42, component(JsonPrimitive("42")).intData())
        // The wire sends numbers as doubles; the fraction is dropped.
        assertEquals(42, component(JsonPrimitive("42.9")).intData())
        assertEquals(7, component(JsonPrimitive("nope")).intData(default = 7))
        assertEquals(0, component(null).intData())
    }

    @Test
    fun `boolean data only accepts strict booleans`() {
        assertEquals(true, component(JsonPrimitive("true")).booleanData())
        assertEquals(false, component(JsonPrimitive("false")).booleanData())
        assertEquals(false, component(JsonPrimitive("yes")).booleanData())
        assertEquals(true, component(JsonPrimitive("yes")).booleanData(default = true))
        assertEquals(false, component(null).booleanData())
    }

    @Test
    fun `structured data decodes into a config class`() {
        val data = JsonObject(
            mapOf(
                "title" to JsonPrimitive("Filter"),
                "count" to JsonPrimitive(3),
            ),
        )

        assertEquals(Config("Filter", 3), component(data).decodeData<Config>())
        assertNull(component(null).decodeData<Config>())
    }
}
