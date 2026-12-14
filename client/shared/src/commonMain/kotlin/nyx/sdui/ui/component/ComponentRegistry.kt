package nyx.sdui.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import nyx.sdui.components.base.Component
import nyx.sdui.components.base.ComponentType
import nyx.sdui.ui.ComponentActions
import nyx.sdui.ui.stringData

/**
 * Everything a component renderer needs: the node to draw, the callbacks a
 * page can trigger, the layout slot to draw into, and the registry (so a
 * layout spec can render its children).
 */
class ComponentContext(
    val component: Component,
    val actions: ComponentActions,
    val modifier: Modifier,
    val registry: ComponentRegistry,
)

/** Draws one component type - the unit a custom component is made of. */
fun interface ComponentSpec {
    @Composable
    fun Content(context: ComponentContext)
}

/**
 * Extension point for the View layer: maps component types (or custom names)
 * to renderers. `ComponentRenderer` consults the registry first and falls back
 * to the built-in widgets, so an app can
 *
 *  - override a built-in widget with its own design, or
 *  - add a fully custom widget without touching the SDUI library:
 *
 *  ```
 *  val registry = ComponentRegistry()
 *      .registerCustom("loyalty-card") { context ->
 *          LoyaltyCard(context.component, context.actions)
 *      }
 *  CompositionLocalProvider(LocalComponentRegistry provides registry) { ... }
 *  ```
 *
 *  The server emits it as `Custom("loyalty-card")` (ComponentType.CUSTOM,
 *  data = the name), so pages and clients evolve independently.
 */
class ComponentRegistry {

    private val specs = mutableMapOf<ComponentType, ComponentSpec>()
    private val customSpecs = mutableMapOf<String, ComponentSpec>()

    /** Overrides (or adds) the renderer for a protocol component type. */
    fun register(type: ComponentType, spec: ComponentSpec): ComponentRegistry = apply {
        require(type != ComponentType.CUSTOM) { "Use registerCustom(name, spec) for CUSTOM components." }
        specs[type] = spec
    }

    fun register(type: ComponentType, content: @Composable ComponentContext.() -> Unit): ComponentRegistry =
        register(type, ComponentSpec { it.content() })

    /** Adds a fully custom widget, addressed by [name] from the server's `Custom(name)` DSL. */
    fun registerCustom(name: String, spec: ComponentSpec): ComponentRegistry = apply {
        require(name.isNotBlank()) { "A custom component needs a name." }
        customSpecs[name] = spec
    }

    fun registerCustom(name: String, content: @Composable ComponentContext.() -> Unit): ComponentRegistry =
        registerCustom(name, ComponentSpec { it.content() })

    /** The renderer for [component], or null when the built-in widgets should handle it. */
    fun specFor(component: Component): ComponentSpec? =
        if (component.type == ComponentType.CUSTOM) {
            customSpecs[component.stringData()]
        } else {
            specs[component.type]
        }

    fun supports(component: Component): Boolean = specFor(component) != null

    companion object {
        /** Empty registry: only the built-in widgets render. */
        val Empty = ComponentRegistry()
    }
}

/**
 * Registry used by the current [nyx.sdui.ui.ComponentRenderer] tree. Platforms
 * and tests provide their own with `CompositionLocalProvider`; the default
 * renders just the built-in widgets.
 */
val LocalComponentRegistry = compositionLocalOf { ComponentRegistry.Empty }
