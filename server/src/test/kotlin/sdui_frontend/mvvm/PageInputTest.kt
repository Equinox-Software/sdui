package sdui_frontend.mvvm

import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PageInputTest {

    private val input = PageInput(
        mapOf(
            "name" to JsonPrimitive("Ada"),
            "qty" to JsonPrimitive("2.0"),
            "count" to JsonPrimitive(3),
            "blank" to JsonPrimitive("  "),
            "pay" to JsonPrimitive("1"),
        ),
    )

    @Test
    fun `string accessors distinguish missing, empty and blank`() {
        assertEquals("Ada", input.string("name"))
        assertEquals("", input.string("missing"))
        assertEquals("fallback", input.string("missing", "fallback"))
        assertNull(input.stringOrNull("missing"))
        assertEquals("  ", input.stringOrNull("blank"))
        assertNull(input.stringOrBlank("blank"))
        assertEquals("Ada", input.stringOrBlank("name"))
    }

    @Test
    fun `int parsing accepts ints and slider floats`() {
        assertEquals(2, input.int("qty"))
        assertEquals(3, input.int("count"))
        assertEquals(0, input.int("name"))
        assertEquals(7, input.int("missing", 7))
        assertEquals(3, input.intOrNull("count"))
        assertNull(input.intOrNull("missing"))
    }

    @Test
    fun `has and isOne encode presence intents`() {
        assertTrue(input.has("pay"))
        assertTrue("pay" in input)
        assertFalse(input.has("missing"))
        assertTrue(input.isOne("pay"))
        assertFalse(input.isOne("name"))
    }

    @Test
    fun `of builds typed input and skips nulls and unsupported values`() {
        val built = PageInput.of("a" to "x", "b" to 4, "c" to true, "d" to null, "e" to Any(), "f" to JsonPrimitive("raw"))
        assertEquals("x", built.string("a"))
        assertEquals(4, built.int("b"))
        assertEquals("true", built.string("c"))
        assertFalse(built.has("d"))
        assertFalse(built.has("e"))
        assertEquals("raw", built.string("f"))
        assertTrue(PageInput.Empty.values.isEmpty())
        assertFalse(PageInput.Empty.has("a"))
    }

    @Test
    fun `double reads decimal quantities with dot or comma`() {
        val input = PageInput.of("meters" to "2.5", "comma" to "1,25", "bad" to "abc")
        assertEquals(2.5, input.double("meters"))
        assertEquals(1.25, input.double("comma"))
        assertEquals(1.0, input.double("bad", 1.0))
        assertEquals(0.0, input.double("missing"))
        assertEquals(null, input.doubleOrNull("bad"))
    }
}
