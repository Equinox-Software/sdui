package nyx.sdui.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import kotlinx.serialization.json.JsonPrimitive
import nyx.sdui.components.base.CAction
import nyx.sdui.components.base.Component
import nyx.sdui.components.base.ComponentType
import nyx.sdui.ui.component.ComponentRegistry
import nyx.sdui.ui.component.LocalComponentRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The registry is the extension point for fully custom components: an app
 * registers a renderer by name (no protocol or library change), can override
 * a built-in widget, and unknown custom names degrade gracefully.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomComponentTest {

    @get:Rule
    val compose = createComposeRule()

    private class NoopActions : ComponentActions {
        override fun onPageDataChanged(id: String, value: String) = Unit
        override fun onAction(action: CAction) = Unit
    }

    private fun custom(name: String) = Component(
        id = "custom-1",
        type = ComponentType.CUSTOM,
        data = JsonPrimitive(name),
    )

    @Test
    fun `a registered custom component renders its own content`() {
        val registry = ComponentRegistry().registerCustom("loyalty-card") { context ->
            Text("Points: ${context.component.stringData()}")
        }
        compose.setContent {
            CompositionLocalProvider(LocalComponentRegistry provides registry) {
                ComponentRenderer(custom("loyalty-card"), NoopActions())
            }
        }

        compose.onNodeWithText("Points: loyalty-card").assertIsDisplayed()
    }

    @Test
    fun `an unregistered custom component shows a friendly placeholder`() {
        compose.setContent { ComponentRenderer(custom("future-widget"), NoopActions()) }

        compose.onNodeWithText("Custom element unavailable").assertIsDisplayed()
        compose.onNodeWithText("This app version doesn't know 'future-widget'. Please update the app.")
            .assertIsDisplayed()
    }

    @Test
    fun `an app can override a built-in component type`() {
        val registry = ComponentRegistry().register(ComponentType.TEXT) { context ->
            Text("Branded ${context.component.stringData()}")
        }
        compose.setContent {
            CompositionLocalProvider(LocalComponentRegistry provides registry) {
                ComponentRenderer(
                    Component(id = "t", type = ComponentType.TEXT, data = JsonPrimitive("text")),
                    NoopActions(),
                )
            }
        }

        compose.onNodeWithText("Branded text").assertIsDisplayed()
    }

    @Test
    fun `without a registry the built-in widgets still render`() {
        compose.setContent {
            ComponentRenderer(
                Component(id = "t", type = ComponentType.TEXT, data = JsonPrimitive("Plain")),
                NoopActions(),
            )
        }

        compose.onNodeWithText("Plain").assertIsDisplayed()
    }

    @Test
    fun `custom components can render children through the registry`() {
        val registry = ComponentRegistry().registerCustom("section") { context ->
            androidx.compose.foundation.layout.Column {
                context.component.children.orEmpty().forEach {
                    context.registry.let { _ -> ComponentRenderer(it, context.actions) }
                }
            }
        }
        val section = Component(
            id = "section",
            type = ComponentType.CUSTOM,
            data = JsonPrimitive("section"),
            children = listOf(
                Component(id = "child", type = ComponentType.TEXT, data = JsonPrimitive("nested text")),
            ),
        )
        compose.setContent {
            CompositionLocalProvider(LocalComponentRegistry provides registry) {
                ComponentRenderer(section, NoopActions())
            }
        }

        compose.onNodeWithText("nested text").assertIsDisplayed()
    }
}
