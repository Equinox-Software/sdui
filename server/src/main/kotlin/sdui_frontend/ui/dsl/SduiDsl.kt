package sdui_frontend.ui.dsl

import sdui_frontend.ui.action.CAction
import sdui_frontend.ui.capability.Capability
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.component.TopLevelGeneric
import sdui_frontend.ui.component.TopLevelLayout
import sdui_frontend.ui.component.TopLevelWidget
import sdui_frontend.ui.type.ComponentType

/**
 * Compose-like builders for SDUI pages:
 *
 * ```
 * call.respond(
 *     Column(Modifier.padding(16)) {
 *         Text("Hello")
 *         TextField(key = "name")
 *         Text(bind = "name")
 *         Button("Send", onClick = { carry("name"); navigate("next") })
 *         CapabilityButton(Capability.NFC)
 *     },
 * )
 * ```
 */
@DslMarker
annotation class SduiDsl

@SduiDsl
class UiScope internal constructor(
    private val parent: AppComponent,
    private val ids: IdGenerator,
) {

    // --- layouts ---

    fun Column(
        modifier: SduiModifier = Modifier,
        action: (CAction.() -> Unit)? = null,
        content: UiScope.() -> Unit = {},
    ) {
        add(ComponentType.VERTICAL, modifier, action, content)
    }

    fun Row(
        modifier: SduiModifier = Modifier,
        action: (CAction.() -> Unit)? = null,
        content: UiScope.() -> Unit = {},
    ) {
        add(ComponentType.HORIZONTAL, modifier, action, content)
    }

    fun Box(
        modifier: SduiModifier = Modifier,
        action: (CAction.() -> Unit)? = null,
        content: UiScope.() -> Unit = {},
    ) {
        add(ComponentType.BOX, modifier, action, content)
    }

    fun LazyColumn(
        modifier: SduiModifier = Modifier,
        action: (CAction.() -> Unit)? = null,
        content: UiScope.() -> Unit = {},
    ) {
        add(ComponentType.SCROLL_VERTICAL, modifier, action, content)
    }

    fun LazyRow(
        modifier: SduiModifier = Modifier,
        action: (CAction.() -> Unit)? = null,
        content: UiScope.() -> Unit = {},
    ) {
        add(ComponentType.SCROLL_HORIZONTAL, modifier, action, content)
    }

    // --- widgets ---

    /**
     * Text component. With [bind] the client shows the live page-data value of that key
     * (falling back to [text]) instead of a static string.
     */
    fun Text(
        text: String = "",
        modifier: SduiModifier = Modifier,
        bind: String? = null,
        action: (CAction.() -> Unit)? = null,
    ) {
        parent.children?.add(textComponent(ids, text, bind, modifier, action))
    }

    /** Text input bound to [key]; the entered value flows back to the server under that key. */
    fun TextField(
        key: String,
        value: String = "",
        modifier: SduiModifier = Modifier,
        label: String? = null,
    ) {
        parent.children?.add(
            TopLevelWidget.editText(
                id = key,
                text = value,
                style = modifier.toCStyle(),
                label = label,
            ),
        )
    }

    fun Image(
        url: String,
        modifier: SduiModifier = Modifier,
        action: (CAction.() -> Unit)? = null,
    ) {
        parent.children?.add(
            TopLevelWidget.image(
                id = ids.next("image"),
                url = url,
                action = action?.let { CAction().apply(it) },
                style = modifier.toCStyle(),
            ),
        )
    }

    fun Button(
        text: String,
        modifier: SduiModifier = Modifier,
        onClick: CAction.() -> Unit,
    ) {
        parent.children?.add(
            TopLevelWidget.button(
                id = ids.next("button"),
                text = text,
                style = modifier.toCStyle(),
                action = CAction().apply(onClick),
            ),
        )
    }

    /** Button that asks the client for a hardware capability. */
    fun CapabilityButton(
        capability: Capability,
        label: String = capability.name,
        parameters: Map<String, String> = emptyMap(),
        modifier: SduiModifier = Modifier,
    ) {
        Button(label, modifier) { requestCapability(capability, parameters) }
    }

    /** Free-hand drawing area (e.g. a contract signature); the value flows back under [key]. */
    fun Signature(
        key: String,
        label: String? = null,
        modifier: SduiModifier = Modifier,
    ) {
        parent.children?.add(
            AppComponent(
                id = key,
                type = ComponentType.SIGNATURE,
                style = modifier.toCStyle(),
                data = label?.let { kotlinx.serialization.json.JsonPrimitive(it) },
            ),
        )
    }

    fun Divider(modifier: SduiModifier = Modifier) {
        parent.children?.add(TopLevelGeneric.divider(ids.next("divider"), modifier.toCStyle()))
    }

    // --- helpers ---

    /** Compose-like loop: unrolls [values] into children at build time. */
    fun <T> items(values: Iterable<T>, content: UiScope.(T) -> Unit) {
        values.forEach { content(it) }
    }

    private fun add(
        type: ComponentType,
        modifier: SduiModifier,
        action: (CAction.() -> Unit)?,
        content: UiScope.() -> Unit,
    ) {
        val component = AppComponent(
            id = ids.next(type.name.lowercase()),
            type = type,
            action = action?.let { CAction().apply(it) },
            style = modifier.toCStyle(),
        )
        parent.children?.add(component)
        UiScope(component, ids).content()
    }
}

/** Marks the page as live: the client subscribes to [path] and refreshes on events. */
fun AppComponent.live(path: String): AppComponent = apply { live = path }

private fun textComponent(
    ids: IdGenerator,
    text: String,
    bind: String?,
    modifier: SduiModifier,
    action: (CAction.() -> Unit)?,
): AppComponent = TopLevelWidget.text(
    id = ids.next("text"),
    text = text,
    action = action?.let { CAction().apply(it) },
    style = modifier.toCStyle(),
).apply { dataKey = bind }

/** Root-level text, e.g. for routes that answer with a single widget. */
fun Text(
    text: String = "",
    modifier: SduiModifier = Modifier,
    bind: String? = null,
    action: (CAction.() -> Unit)? = null,
): AppComponent = textComponent(IdGenerator(), text, bind, modifier, action)

// --- root builders, so a page can start with any layout ---

fun Column(
    modifier: SduiModifier = Modifier,
    action: (CAction.() -> Unit)? = null,
    content: UiScope.() -> Unit = {},
): AppComponent = root(ComponentType.VERTICAL, modifier, action, content)

fun Row(
    modifier: SduiModifier = Modifier,
    action: (CAction.() -> Unit)? = null,
    content: UiScope.() -> Unit = {},
): AppComponent = root(ComponentType.HORIZONTAL, modifier, action, content)

fun Box(
    modifier: SduiModifier = Modifier,
    action: (CAction.() -> Unit)? = null,
    content: UiScope.() -> Unit = {},
): AppComponent = root(ComponentType.BOX, modifier, action, content)

fun LazyColumn(
    modifier: SduiModifier = Modifier,
    action: (CAction.() -> Unit)? = null,
    content: UiScope.() -> Unit = {},
): AppComponent = root(ComponentType.SCROLL_VERTICAL, modifier, action, content)

fun LazyRow(
    modifier: SduiModifier = Modifier,
    action: (CAction.() -> Unit)? = null,
    content: UiScope.() -> Unit = {},
): AppComponent = root(ComponentType.SCROLL_HORIZONTAL, modifier, action, content)

private fun root(
    type: ComponentType,
    modifier: SduiModifier,
    action: (CAction.() -> Unit)?,
    content: UiScope.() -> Unit,
): AppComponent {
    val ids = IdGenerator()
    val root = AppComponent(
        id = ids.next(type.name.lowercase()),
        type = type,
        action = action?.let { CAction().apply(it) },
        style = modifier.toCStyle(),
    )
    UiScope(root, ids).content()
    return root
}
