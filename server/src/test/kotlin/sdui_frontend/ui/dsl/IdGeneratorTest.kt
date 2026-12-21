package sdui_frontend.ui.dsl

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class IdGeneratorTest {

    @Test
    fun `ids count up per generator`() {
        val ids = IdGenerator()

        assertEquals("btn-0", ids.next("btn"))
        assertEquals("btn-1", ids.next("btn"))
        assertEquals("btn-2", ids.next("btn"))
    }

    @Test
    fun `the counter is shared across prefixes`() {
        val ids = IdGenerator()

        assertEquals("row-0", ids.next("row"))
        assertEquals("cell-1", ids.next("cell"))
        assertEquals("row-2", ids.next("row"))
    }

    @Test
    fun `separate generators do not share the counter`() {
        val a = IdGenerator()
        val b = IdGenerator()

        assertEquals("x-0", a.next("x"))
        assertEquals("x-1", a.next("x"))
        assertEquals("x-0", b.next("x"))
        assertNotEquals(a.next("x"), b.next("x"))
    }
}
