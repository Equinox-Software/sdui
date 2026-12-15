package nyx.sdui.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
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
        val data = kotlinx.serialization.json.Json.decodeFromString<nyx.sdui.components.base.SignatureData>(json)
        assertTrue(data.strokes.isNotEmpty())
        assertTrue(data.strokes.first().size > 1)
        assertTrue(data.strokes.first().all { it.x in 0f..1f && it.y in 0f..1f })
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
