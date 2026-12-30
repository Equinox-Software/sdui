package nyx.sdui.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import kotlinx.serialization.json.JsonPrimitive
import nyx.sdui.components.base.CAction
import nyx.sdui.components.base.Component
import nyx.sdui.components.base.ComponentType
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ComponentRendererTest {

    @get:Rule
    val compose = createComposeRule()

    private class RecordingActions(
        private val pageData: Map<String, Any> = emptyMap(),
    ) : ComponentActions {
        var lastAction: CAction? = null
        var lastPageData: Pair<String, String>? = null

        override fun onPageDataChanged(id: String, value: String) {
            lastPageData = id to value
        }

        override fun onAction(action: CAction) {
            lastAction = action
        }

        override fun pageValue(key: String): String? = pageData[key]?.toString()
    }

    @Test
    fun `text component renders its data`() {
        compose.setContent {
            ComponentRenderer(
                Component(id = "t", type = ComponentType.TEXT, data = JsonPrimitive("Hello SDUI")),
                RecordingActions(),
            )
        }

        compose.onNodeWithText("Hello SDUI").assertIsDisplayed()
    }

    @Test
    fun `nested layout renders all children`() {
        compose.setContent {
            ComponentRenderer(
                Component(
                    id = "root",
                    type = ComponentType.VERTICAL,
                    children = listOf(
                        Component(id = "one", type = ComponentType.TEXT, data = JsonPrimitive("first")),
                        Component(
                            id = "box",
                            type = ComponentType.BOX,
                            children = listOf(
                                Component(id = "two", type = ComponentType.TEXT, data = JsonPrimitive("second")),
                            ),
                        ),
                    ),
                ),
                RecordingActions(),
            )
        }

        compose.onNodeWithText("first").assertIsDisplayed()
        compose.onNodeWithText("second").assertIsDisplayed()
    }

    @Test
    fun `button click dispatches the action`() {
        val actions = RecordingActions()
        compose.setContent {
            ComponentRenderer(
                Component(
                    id = "b",
                    type = ComponentType.BUTTON,
                    data = JsonPrimitive("Go"),
                    action = CAction(navigate = "c", keys = listOf("k")),
                ),
                actions,
            )
        }

        compose.onNodeWithText("Go").performClick()

        assertEquals(CAction(navigate = "c", keys = listOf("k")), actions.lastAction)
    }

    @Test
    fun `button capability request is dispatched`() {
        val actions = RecordingActions()
        val request = nyx.sdui.hardware.CapabilityRequest("scan", nyx.sdui.hardware.Capability.NFC)
        compose.setContent {
            ComponentRenderer(
                Component(
                    id = "b",
                    type = ComponentType.BUTTON,
                    data = JsonPrimitive("Scan"),
                    action = CAction(request = request),
                ),
                actions,
            )
        }

        compose.onNodeWithText("Scan").performClick()

        assertEquals(CAction(request = request), actions.lastAction)
    }

    @Test
    fun `edit text reports entered data`() {
        val actions = RecordingActions()
        compose.setContent {
            ComponentRenderer(
                Component(id = "field", type = ComponentType.EDIT_TEXT, data = JsonPrimitive("")),
                actions,
            )
        }

        compose.onNode(hasSetTextAction()).performTextInput("typed")

        assertEquals("field" to "typed", actions.lastPageData)
    }

    @Test
    fun `edit text renders a prefilled value`() {
        val actions = RecordingActions()
        compose.setContent {
            ComponentRenderer(
                Component(id = "prefilled", type = ComponentType.EDIT_TEXT, data = JsonPrimitive("Ada")),
                actions,
            )
        }
        compose.onNodeWithText("Ada").assertIsDisplayed()
    }

    @Test
    fun `edit text tolerates null data`() {
        compose.setContent {
            ComponentRenderer(
                Component(
                    id = "empty",
                    type = ComponentType.EDIT_TEXT,
                    data = kotlinx.serialization.json.JsonNull,
                ),
                RecordingActions(),
            )
        }
        compose.waitForIdle()
    }

    @Test
    fun `edit text mirrors values written from outside like a scan result`() {
        val data = androidx.compose.runtime.mutableStateMapOf<String, Any>()
        val actions = object : ComponentActions {
            override fun onPageDataChanged(id: String, value: String) {}
            override fun onAction(action: CAction) {}
            override fun pageValue(key: String): String? = data[key]?.toString()
        }
        compose.setContent {
            ComponentRenderer(
                Component(id = "field", type = ComponentType.EDIT_TEXT, data = JsonPrimitive("")),
                actions,
            )
        }

        // A scan engine writes its result into page data under the field's key.
        compose.runOnIdle { data["field"] = "4006381333931" }
        compose.waitForIdle()

        compose.onNodeWithText("4006381333931").assertIsDisplayed()
    }

    @Test
    fun `edit text with a scanner request shows a scan button that dispatches it`() {
        val actions = RecordingActions()
        val request = nyx.sdui.hardware.CapabilityRequest(
            "barcode_scanner",
            nyx.sdui.hardware.Capability.BARCODE_SCANNER,
            resultKey = "field",
        )
        compose.setContent {
            ComponentRenderer(
                Component(
                    id = "field",
                    type = ComponentType.EDIT_TEXT,
                    data = JsonPrimitive(""),
                    action = CAction(request = request),
                ),
                actions,
            )
        }

        compose.onNodeWithContentDescription("Scan").performClick()

        assertEquals(CAction(request = request), actions.lastAction)
    }

    @Test
    fun `radio group reports the chosen option`() {
        val actions = RecordingActions()
        compose.setContent {
            ComponentRenderer(
                Component(
                    id = "size",
                    type = ComponentType.RADIO_GROUP,
                    data = JsonPrimitive("S"),
                    options = listOf("S", "M"),
                ),
                actions,
            )
        }

        compose.onNodeWithText("M").performClick()

        assertEquals("size" to "M", actions.lastPageData)
    }

    @Test
    fun `selectable row toggles its key in the selection group`() {
        val data = androidx.compose.runtime.mutableStateMapOf<String, Any>()
        val actions = object : ComponentActions {
            override fun onPageDataChanged(id: String, value: String) {
                data[id] = value
            }

            override fun onAction(action: CAction) {}
            override fun pageValue(key: String): String? = data[key]?.toString()
        }
        compose.setContent {
            ComponentRenderer(
                Component(
                    id = "row-1",
                    type = ComponentType.SELECTABLE_ROW,
                    data = JsonPrimitive("Row one"),
                    selectGroup = "selection",
                ),
                actions,
            )
        }

        compose.onNodeWithText("Row one").performClick()
        compose.waitForIdle()
        assertEquals("row-1", data["selection"])

        compose.onNodeWithText("Row one").performClick()
        compose.waitForIdle()
        assertEquals("", data["selection"])
    }

    @Test
    fun `dropdown applies its choice to every selected row`() {
        val data = androidx.compose.runtime.mutableStateMapOf<String, Any>("selection" to "row-1,row-3")
        val actions = object : ComponentActions {
            override fun onPageDataChanged(id: String, value: String) {
                data[id] = value
            }

            override fun onAction(action: CAction) {}
            override fun pageValue(key: String): String? = data[key]?.toString()
        }
        compose.setContent {
            ComponentRenderer(
                Component(
                    id = "bulk",
                    type = ComponentType.DROPDOWN,
                    options = listOf("Oak", "Walnut"),
                    applyToSelection = "selection",
                ),
                actions,
            )
        }

        compose.onNodeWithText("Select ▾").performClick()
        compose.onNodeWithText("Walnut").performClick()
        compose.waitForIdle()

        assertEquals("Walnut", data["bulk"])
        assertEquals("Walnut", data["row-1"])
        assertEquals("Walnut", data["row-3"])
        assertEquals(null, data["row-2"])
    }

    private fun stateActions(data: androidx.compose.runtime.snapshots.SnapshotStateMap<String, Any>) =
        object : ComponentActions {
            override fun onPageDataChanged(id: String, value: String) {
                data[id] = value
            }

            override fun onAction(action: CAction) {}
            override fun pageValue(key: String): String? = data[key]?.toString()
        }

    @Test
    fun `table renders rows filters by search and reports switch changes`() {
        val data = androidx.compose.runtime.mutableStateMapOf<String, Any>()
        val table = nyx.sdui.components.base.TableData(
            columns = listOf(
                nyx.sdui.components.base.TableColumn("name", "Name"),
                nyx.sdui.components.base.TableColumn("on", "On", kind = "switch"),
            ),
            rows = listOf(
                nyx.sdui.components.base.TableRow("r1", mapOf("name" to "Chair", "on" to "true")),
                nyx.sdui.components.base.TableRow("r2", mapOf("name" to "Sofa", "on" to "false")),
            ),
        )
        compose.setContent {
            ComponentRenderer(
                Component(
                    id = "t",
                    type = ComponentType.TABLE,
                    data = kotlinx.serialization.json.Json.encodeToJsonElement(
                        nyx.sdui.components.base.TableData.serializer(),
                        table,
                    ),
                ),
                stateActions(data),
            )
        }

        compose.onNodeWithText("Chair").assertIsDisplayed()
        compose.onNodeWithText("Sofa").assertIsDisplayed()
        // Boolean cells report their initial value like any input.
        compose.waitForIdle()
        assertEquals("true", data["t.r1.on"])

        // The only toggleable here is the first row's switch.
        compose.onAllNodes(androidx.compose.ui.test.isToggleable())[0].performClick()
        compose.waitForIdle()
        assertEquals("false", data["t.r1.on"])

        // Search filters the rows on the client (case-insensitive; lowercase so
        // the search field itself doesn't match the cell text assertion).
        compose.onNode(hasSetTextAction()).performTextInput("sofa")
        compose.waitForIdle()
        compose.onNodeWithText("Sofa").assertIsDisplayed()
        assertTrue(runCatching { compose.onNodeWithText("Chair").assertExists() }.isFailure)
    }

    @Test
    fun `table row selection writes the selected ids`() {
        val data = androidx.compose.runtime.mutableStateMapOf<String, Any>()
        val table = nyx.sdui.components.base.TableData(
            columns = listOf(nyx.sdui.components.base.TableColumn("name", "Name")),
            rows = listOf(
                nyx.sdui.components.base.TableRow("r1", mapOf("name" to "Chair")),
                nyx.sdui.components.base.TableRow("r2", mapOf("name" to "Sofa")),
            ),
            selectionKey = "picked",
        )
        compose.setContent {
            ComponentRenderer(
                Component(
                    id = "t",
                    type = ComponentType.TABLE,
                    data = kotlinx.serialization.json.Json.encodeToJsonElement(
                        nyx.sdui.components.base.TableData.serializer(),
                        table,
                    ),
                ),
                stateActions(data),
            )
        }

        // [0] is select-all, then one checkbox per row.
        compose.onAllNodes(androidx.compose.ui.test.isToggleable())[1].performClick()
        compose.waitForIdle()
        assertEquals("r1", data["picked"])

        compose.onAllNodes(androidx.compose.ui.test.isToggleable())[2].performClick()
        compose.waitForIdle()
        assertEquals("r1,r2", data["picked"])
    }

    @Test
    fun `island shows its localised label then the loaded content`() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val actions = object : ComponentActions {
            override fun onPageDataChanged(id: String, value: String) {}
            override fun onAction(action: CAction) {}
            override suspend fun loadIsland(route: String): Component? {
                gate.await()
                return nyx.sdui.textComponent("loaded", "Loaded content")
            }
        }
        compose.setContent {
            ComponentRenderer(
                Component(
                    id = "island",
                    type = ComponentType.ISLAND,
                    data = JsonPrimitive("Loading section"),
                    islandRoute = "island/demo",
                ),
                actions,
            )
        }

        // While the island loads, the server-localised label is shown in place.
        compose.onNodeWithText("Loading section").assertIsDisplayed()

        compose.runOnIdle { gate.complete(Unit) }
        compose.waitForIdle()

        compose.onNodeWithText("Loaded content").assertIsDisplayed()
    }

    @Test
    fun `failed island shows the server's localised retry label`() {
        val actions = object : ComponentActions {
            override fun onPageDataChanged(id: String, value: String) {}
            override fun onAction(action: CAction) {}
            override suspend fun loadIsland(route: String): Component? = null
        }
        compose.setContent {
            ComponentRenderer(
                Component(
                    id = "island",
                    type = ComponentType.ISLAND,
                    data = JsonPrimitive("Abschnitt wird geladen…"),
                    label = "Erneut versuchen",
                    islandRoute = "island/demo",
                ),
                actions,
            )
        }

        compose.waitForIdle()
        compose.onNodeWithText("Erneut versuchen").assertIsDisplayed()
    }

    @Test
    fun `bound text shows the page data value`() {
        val data = androidx.compose.runtime.mutableStateMapOf<String, Any>("username" to "live value")
        val actions = object : ComponentActions {
            override fun onPageDataChanged(id: String, value: String) {}
            override fun onAction(action: CAction) {}
            override fun pageValue(key: String): String? = data[key]?.toString()
        }
        compose.setContent {
            ComponentRenderer(
                Component(
                    id = "t",
                    type = ComponentType.TEXT,
                    data = JsonPrimitive("fallback"),
                    dataKey = "username",
                ),
                actions,
            )
        }

        compose.onNodeWithText("live value").assertIsDisplayed()

        compose.runOnIdle { data["username"] = "updated value" }
        compose.waitForIdle()

        compose.onNodeWithText("updated value").assertIsDisplayed()
    }

    @Test
    fun `bound text falls back to static data`() {
        compose.setContent {
            ComponentRenderer(
                Component(
                    id = "t",
                    type = ComponentType.TEXT,
                    data = JsonPrimitive("fallback"),
                    dataKey = "missing",
                ),
                RecordingActions(),
            )
        }

        compose.onNodeWithText("fallback").assertIsDisplayed()
    }

    @Test
    fun `signature pad reports drawn strokes as normalized data`() {
        var pageData: Pair<String, String>? = null
        val actions = object : ComponentActions {
            override fun onPageDataChanged(id: String, value: String) {
                pageData = id to value
            }

            override fun onAction(action: CAction) {}
        }
        compose.setContent {
            ComponentRenderer(Component(id = "signature", type = ComponentType.SIGNATURE), actions)
        }

        compose.onNodeWithTag("signature").performTouchInput {
            swipe(start = Offset(10f, 10f), end = Offset(100f, 50f), durationMillis = 100)
        }

        val (id, json) = pageData!!
        assertEquals("signature", id)
        assertTrue('\n' !in json, json)
        val data = kotlinx.serialization.json.Json.decodeFromString<nyx.sdui.components.base.SignatureData>(json)
        assertTrue(data.strokes.isNotEmpty())
        assertTrue(data.strokes.first().size > 1)
        assertTrue(data.strokes.first().all { it.x in 0f..1f && it.y in 0f..1f })
    }

    @Test
    fun `signature pad renders its label data safely`() {
        compose.setContent {
            ComponentRenderer(
                Component(
                    id = "signature-label",
                    type = ComponentType.SIGNATURE,
                    data = JsonPrimitive("Sign here"),
                ),
                RecordingActions(),
            )
        }
        compose.onNodeWithText("Sign here").assertIsDisplayed()
    }

    @Test
    fun `lazy layouts render children`() {
        compose.setContent {
            ComponentRenderer(
                Component(
                    id = "list",
                    type = ComponentType.SCROLL_VERTICAL,
                    children = (1..5).map {
                        Component(id = "item-$it", type = ComponentType.TEXT, data = JsonPrimitive("Item $it"))
                    },
                ),
                RecordingActions(),
            )
        }

        compose.onNodeWithText("Item 1").assertIsDisplayed()
        compose.onNodeWithText("Item 5").assertIsDisplayed()
    }
}
