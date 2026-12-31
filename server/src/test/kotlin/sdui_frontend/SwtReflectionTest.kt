package sdui_frontend

import sdui_frontend.swtbridge.SwtKind
import sdui_frontend.swtbridge.SwtNodeMapper
import kotlin.test.Test
import kotlin.test.assertEquals

class SwtReflectionTest {
    private class Label {
        fun getText(): String = "Reflected label"
        fun getStyle(): Int = 0
        fun getData(): Any? = null
    }

    private class Composite {
        private val kids = arrayOf(Label())
        fun getText(): String = ""
        fun getStyle(): Int = 0
        fun getChildren(): Array<Any> = kids.toList().toTypedArray()
        fun getData(): Any? = null
        fun getLayout(): Any? = null
    }

    @Test
    fun `external SWT like widget objects are read through reflection`() {
        val node = SwtNodeMapper.fromExternal(Composite())
        assertEquals(SwtKind.COMPOSITE, node.kind)
        assertEquals(1, node.children.size)
        assertEquals("Reflected label", node.children.first().text)
        assertEquals(SwtKind.LABEL, node.children.first().kind)
    }
}
