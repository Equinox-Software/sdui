package sdui_frontend

import kotlinx.serialization.json.Json
import sdui_frontend.domain.PickingOrder
import sdui_frontend.domain.PickingStatus
import sdui_frontend.domain.WarehouseEvent
import sdui_frontend.login.RouteTokenResponse
import sdui_frontend.login.UserLogin
import sdui_frontend.model.HealthResponse
import sdui_frontend.ui.action.BottomSheetSpec
import sdui_frontend.ui.action.DialogSpec
import sdui_frontend.ui.component.TableColumn
import sdui_frontend.ui.component.TableData
import sdui_frontend.ui.component.TableRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModelSerializationTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `dialog spec has client friendly defaults`() {
        val spec = json.decodeFromString<DialogSpec>("""{"title":"Delete?"}""")

        assertEquals("Delete?", spec.title)
        assertNull(spec.message)
        assertEquals("OK", spec.confirmText)
        assertEquals("Cancel", spec.cancelText)
        assertNull(spec.confirm)
        assertNull(spec.content)
    }

    @Test
    fun `dialog spec round trips`() {
        val spec = DialogSpec(title = "Save", message = "Really?", confirmText = "Yes", cancelText = "No")
        assertEquals(spec, json.decodeFromString<DialogSpec>(json.encodeToString(spec)))
    }

    @Test
    fun `bottom sheet spec round trips`() {
        val spec = BottomSheetSpec(title = "Filter", message = "Pick one", confirmText = "Apply")
        assertEquals(spec, json.decodeFromString<BottomSheetSpec>(json.encodeToString(spec)))
    }

    @Test
    fun `table data round trips with defaults`() {
        val table = TableData(
            columns = listOf(TableColumn("name", "Name"), TableColumn("active", "Active", kind = "switch")),
            rows = listOf(TableRow("r1", mapOf("name" to "Chair", "active" to "true"))),
        )
        val decoded = json.decodeFromString<TableData>(json.encodeToString(table))

        assertEquals(table, decoded)
        assertEquals("text", decoded.columns.first().kind)
        assertNull(decoded.selectionKey)
    }

    @Test
    fun `table selection key survives`() {
        val table = TableData(columns = emptyList(), rows = emptyList(), selectionKey = "selectedIds")
        assertEquals("selectedIds", json.decodeFromString<TableData>(json.encodeToString(table)).selectionKey)
    }

    @Test
    fun `picking order starts open and unassigned`() {
        val order = PickingOrder(
            id = "p1",
            warehouse = "Main",
            sku = "SKU-1",
            quantity = 3,
            location = "A-01",
            expectedCode = "123",
        )
        val decoded = json.decodeFromString<PickingOrder>(json.encodeToString(order))

        assertEquals(PickingStatus.OPEN, decoded.status)
        assertNull(decoded.assignee)
        assertEquals(order, decoded)
    }

    @Test
    fun `picking order payload without status decodes as open`() {
        val decoded = json.decodeFromString<PickingOrder>(
            """{"id":"p1","warehouse":"Main","sku":"SKU-1","quantity":3,"location":"A-01","expectedCode":"123"}""",
        )

        assertEquals(PickingStatus.OPEN, decoded.status)
        assertNull(decoded.assignee)
    }

    @Test
    fun `picking status and warehouse events round trip`() {
        for (status in PickingStatus.entries) {
            assertEquals(
                status,
                json.decodeFromString<PickingStatus>(json.encodeToString(status)),
            )
        }
        val event = WarehouseEvent(warehouse = "Main", type = "picked", orderId = "p1", message = "done")
        assertEquals(event, json.decodeFromString<WarehouseEvent>(json.encodeToString(event)))
    }

    @Test
    fun `login models round trip`() {
        val login = UserLogin("abc", "123")
        assertEquals(login, json.decodeFromString<UserLogin>(json.encodeToString(login)))

        val routeToken = RouteTokenResponse("token", 1234, listOf("pos", "delivery"))
        assertEquals(routeToken, json.decodeFromString<RouteTokenResponse>(json.encodeToString(routeToken)))
    }

    @Test
    fun `health response defaults to ok`() {
        val health = json.decodeFromString<HealthResponse>("""{"instance":"i-1","server":"s","api":3}""")

        assertEquals("ok", health.status)
        assertEquals("i-1", health.instance)
        assertEquals(3, health.api)
    }
}
