package sdui_frontend

import kotlinx.serialization.json.jsonPrimitive
import sdui_frontend.ui.action.CAction
import sdui_frontend.ui.capability.Capability
import sdui_frontend.ui.dsl.Box
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.LazyColumn
import sdui_frontend.ui.dsl.Modifier
import sdui_frontend.ui.dsl.Text
import sdui_frontend.ui.dsl.carry
import sdui_frontend.ui.dsl.carryAll
import sdui_frontend.ui.dsl.navigate
import sdui_frontend.ui.type.ComponentType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SduiDslTest {

    @Test
    fun `compose-like nesting builds the component tree`() {
        val page = Column {
            Text("hello")
            Box {
                Text("nested")
            }
        }

        assertEquals(ComponentType.VERTICAL, page.type)
        assertEquals(2, page.children?.size)
        assertEquals(ComponentType.BOX, page.children?.get(1)?.type)
        assertEquals("nested", page.children?.get(1)?.children?.single()?.data?.jsonPrimitive?.content)
    }

    @Test
    fun `ids are generated deterministically and uniquely`() {
        val first = Column { Text("a"); Text("b") }
        val second = Column { Text("a"); Text("b") }

        assertEquals(first.id, second.id)
        val ids = first.children.orEmpty().map { it.id }
        assertEquals(ids.distinct(), ids)
        assertEquals(first.children?.map { it.id }, second.children?.map { it.id })
    }

    @Test
    fun `modifier maps to style and stays null when unused`() {
        val styled = Column(Modifier.padding(8).fillMaxWidth().color(0xFF112233))
        val plain = Column()

        assertEquals(listOf(8, 8, 8, 8), styled.style?.padding)
        assertEquals(-1, styled.style?.width)
        assertEquals(0xFF112233, styled.style?.color)
        assertNull(plain.style)
    }

    @Test
    fun `text can bind to a page-data key`() {
        val bound = Text(bind = "username")
        val static = Text("hello")

        assertEquals("username", bound.dataKey)
        assertNull(static.dataKey)
        assertEquals("hello", static.data?.jsonPrimitive?.content)
    }

    @Test
    fun `text field id is its data key`() {
        val page = Column { TextField("username") }

        assertEquals("username", page.children?.single()?.id)
    }

    @Test
    fun `scan-enabled text field requests the scanner with the field as result key`() {
        val page = Column {
            TextField("barcode", scan = Capability.BARCODE_SCANNER)
            TextField("plain")
        }

        val scan = page.children?.get(0)?.action?.request
        assertEquals(Capability.BARCODE_SCANNER, scan?.capability)
        // The result must land under the field id, so the client fills the field.
        assertEquals("barcode", scan?.resultKey)
        assertNull(page.children?.get(1)?.action)
    }

    @Test
    fun `button actions declare behavior`() {
        val page = Column {
            Button("go") { navigate("next") }
            Button("send") { carry("a", "b"); carry("b") }
        }

        val buttons = page.children.orEmpty()
        assertEquals("next", buttons[0].action?.navigate)
        assertEquals(listOf("a", "b"), buttons[1].action?.keys)
    }

    @Test
    fun `capability button requests the capability with a result key`() {
        val page = Column {
            CapabilityButton(Capability.NFC)
            CapabilityButton(Capability.PAYMENT, parameters = mapOf("amount" to "5"))
        }

        val nfc = page.children?.get(0)?.action?.request
        assertEquals(Capability.NFC, nfc?.capability)
        assertEquals("capability-nfc", nfc?.resultKey)

        val payment = page.children?.get(1)?.action?.request
        assertEquals("5", payment?.parameters?.get("amount"))
    }

    @Test
    fun `items unrolls collections into children`() {
        val page = LazyColumn {
            items(listOf("a", "b", "c")) { value ->
                Text(value)
            }
        }

        assertEquals(3, page.children?.size)
        assertEquals(listOf("a", "b", "c"), page.children?.map { it.data?.jsonPrimitive?.content })
    }

    @Test
    fun `action helper carryAll clears the key filter`() {
        val action = CAction(keys = listOf("x"))
        action.carryAll()
        assertNull(action.keys)
    }

    @Test
    fun `layout action is carried into the component`() {
        val page = Column(action = { click("refresh") })

        assertEquals("refresh", page.action?.click)
    }

    @Test
    fun `root builders support every layout type`() {
        assertTrue(Column().type == ComponentType.VERTICAL)
        assertTrue(Box().type == ComponentType.BOX)
        assertTrue(LazyColumn().type == ComponentType.SCROLL_VERTICAL)
    }
}
