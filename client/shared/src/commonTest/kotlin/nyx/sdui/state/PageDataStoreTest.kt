package nyx.sdui.state

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PageDataStoreTest {

    @Test
    fun `typed values keep their json type`() {
        assertEquals(JsonPrimitive("hi"), PageValue.Text("hi").toJson())
        assertEquals(JsonPrimitive(3.5), PageValue.Number(3.5).toJson())
        assertEquals(JsonPrimitive(true), PageValue.Flag(true).toJson())
        assertEquals(JsonArray(listOf(JsonPrimitive(1))), PageValue.Raw(JsonArray(listOf(JsonPrimitive(1)))).toJson())
    }

    @Test
    fun `numbers render whole values without a decimal point`() {
        assertEquals("4", PageValue.Number(4.0).asString())
        assertEquals("2.5", PageValue.Number(2.5).asString())
    }

    @Test
    fun `from converts code values and rejects what the protocol cannot carry`() {
        assertEquals(PageValue.Text("x"), PageValue.from("x"))
        assertEquals(PageValue.Flag(false), PageValue.from(false))
        assertEquals(PageValue.Number(7.0), PageValue.from(7))
        assertEquals(PageValue.Number(7.0), PageValue.from(7L))
        assertEquals(PageValue.Number(1.5), PageValue.from(1.5))
        assertEquals(PageValue.Raw(JsonNull), PageValue.from(JsonNull))
        assertNull(PageValue.from(Any()))
        assertEquals(PageValue.Text("already"), PageValue.from(PageValue.Text("already")))
    }

    @Test
    fun `fromJson distinguishes strings from numbers and booleans`() {
        assertEquals(PageValue.Text("42"), PageValue.fromJson(JsonPrimitive("42")))
        assertEquals(PageValue.Number(42.0), PageValue.fromJson(JsonPrimitive(42)))
        assertEquals(PageValue.Number(2.5), PageValue.fromJson(JsonPrimitive(2.5)))
        assertEquals(PageValue.Flag(true), PageValue.fromJson(JsonPrimitive(true)))
        assertEquals(PageValue.Flag(false), PageValue.fromJson(JsonPrimitive(false)))
        assertEquals(PageValue.Text(""), PageValue.fromJson(JsonNull))
        assertEquals(PageValue.Raw(JsonArray(emptyList())), PageValue.fromJson(JsonArray(emptyList())))
    }

    @Test
    fun `store keeps typed entries and snapshots selected keys`() {
        val store = PageDataStore()
        store.put("name", "Ada")
        store.put("qty", 3)
        store.put("agree", true)
        store.put("blob", JsonArray(listOf(JsonPrimitive("a"))))

        assertEquals("Ada", store.string("name"))
        assertEquals(PageValue.Number(3.0), store["qty"])
        assertNull(store.string("missing"))

        val all = store.snapshot()
        assertEquals(JsonPrimitive("Ada"), all["name"])
        assertEquals(JsonPrimitive(3.0), all["qty"])
        assertEquals(JsonPrimitive(true), all["agree"])

        val selected = store.snapshot(setOf("name", "agree"))
        assertEquals(setOf("name", "agree"), selected.keys)
        assertTrue(selected.values.all { it is JsonPrimitive })
    }

    @Test
    fun `put ignores unsupported code values but keeps existing ones`() {
        val store = PageDataStore()
        store.put("kept", "before")
        store.put("kept", object : Any() {})
        assertEquals("before", store.string("kept"))
    }

    @Test
    fun `clear empties the store`() {
        val store = PageDataStore()
        store.put("a", "1")
        store.clear()
        assertTrue(store.entries().isEmpty())
        assertTrue(store.snapshot().isEmpty())
    }
}
