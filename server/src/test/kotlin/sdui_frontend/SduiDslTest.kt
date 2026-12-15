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
import sdui_frontend.ui.dsl.dialog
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
    fun `radio group binds its options to the key`() {
        val page = Column { RadioGroup("size", listOf("S", "M"), selected = "S", label = "Size") }

        val radio = page.children?.single()
        assertEquals(ComponentType.RADIO_GROUP, radio?.type)
        assertEquals(listOf("S", "M"), radio?.options)
        assertEquals("size", radio?.dataKey)
        assertEquals("S", radio?.data?.jsonPrimitive?.content)
        assertEquals("Size", radio?.label)
    }

    @Test
    fun `dialog content is a normal component tree sharing the page data`() {
        val action = CAction()
        action.dialog(
            title = "Edit",
            content = {
                SelectableRow("row-1", "selected") { Text("Row 1") }
                Dropdown("bulk", listOf("A", "B"), applyToSelection = "selected")
            },
        ) { carry("bulk") }

        val dialog = action.dialog!!
        val content = dialog.content?.children.orEmpty()
        assertEquals(ComponentType.SELECTABLE_ROW, content[0].type)
        assertEquals("row-1", content[0].dataKey)
        assertEquals("selected", content[0].selectGroup)
        assertEquals(ComponentType.DROPDOWN, content[1].type)
        assertEquals("selected", content[1].applyToSelection)
        assertEquals(listOf("bulk"), dialog.confirm?.keys)
    }

    @Test
    fun `table packs columns rows and selection into its data`() {
        val page = Column {
            Table(
                columns = listOf(
                    sdui_frontend.ui.component.TableColumn("name", "Name"),
                    sdui_frontend.ui.component.TableColumn("on", "On", kind = "switch"),
                ),
                rows = listOf(sdui_frontend.ui.component.TableRow("r1", mapOf("name" to "Chair", "on" to "true"))),
                selectionKey = "picked",
            )
        }

        val table = page.children?.single()
        assertEquals(ComponentType.TABLE, table?.type)
        val data = kotlinx.serialization.json.Json.decodeFromJsonElement(
            sdui_frontend.ui.component.TableData.serializer(),
            table!!.data!!,
        )
        assertEquals(listOf("name", "on"), data.columns.map { it.key })
        assertEquals("switch", data.columns[1].kind)
        assertEquals("Chair", data.rows.single().cells["name"])
        assertEquals("picked", data.selectionKey)
    }

    @Test
    fun `island carries its route and localised labels`() {
        val page = Column { Island("island/demo", label = "Loading…", retryLabel = "Try again") }

        val island = page.children?.single()
        assertEquals(ComponentType.ISLAND, island?.type)
        assertEquals("island/demo", island?.islandRoute)
        assertEquals("Loading…", island?.data?.jsonPrimitive?.content)
        assertEquals("Try again", island?.label)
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
