package nyx.sdui.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ComponentRendererTest {

    @get:Rule
    val compose = createComposeRule()

    private class RecordingActions : ComponentActions {
        var lastAction: CAction? = null
        var lastPageData: Pair<String, String>? = null

        override fun onPageDataChanged(id: String, value: String) {
            lastPageData = id to value
        }

        override fun onAction(action: CAction) {
            lastAction = action
        }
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
