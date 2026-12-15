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

/** Chart shapes the CHART component can draw (see [UiScope.Chart]). */
enum class ChartType { BAR, LINE, AREA, PIE }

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

    /**
     * Responsive grid: the client reflows [content] into [phoneColumns]
     * columns on phones (<600dp), [tabletColumns] from 600dp and
     * [expandedColumns] from 840dp, without another server round-trip -
     * use this for density (tiles, cards), and the request's ViewportBucket
     * only when the page structure itself should change with the width.
     * The gap between cells comes from `Modifier.spacing(...)`.
     */
    fun Grid(
        phoneColumns: Int = 2,
        tabletColumns: Int = 3,
        expandedColumns: Int = 4,
        modifier: SduiModifier = Modifier,
        action: (CAction.() -> Unit)? = null,
        content: UiScope.() -> Unit = {},
    ) {
        val component = AppComponent(
            id = ids.next("grid"),
            type = ComponentType.GRID,
            action = action?.let { CAction().apply(it) },
            style = modifier.toCStyle(),
            data = kotlinx.serialization.json.JsonPrimitive(gridColumnsData(phoneColumns, tabletColumns, expandedColumns)),
        )
        parent.children?.add(component)
        UiScope(component, ids).content()
    }

    /**
     * Conditional block: [content] is only shown on the client while the
     * page-data value of [key] is set (or equals [equals]).
     */
    fun Conditional(
        key: String,
        equals: String? = null,
        modifier: SduiModifier = Modifier,
        content: UiScope.() -> Unit = {},
    ) {
        val component = AppComponent(
            id = ids.next("conditional"),
            type = ComponentType.BOX,
            style = modifier.toCStyle(),
        ).apply {
            visibleWhen = key
            visibleEquals = equals
        }
        parent.children?.add(component)
        UiScope(component, ids).content()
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

    /**
     * Text input bound to [key]; the entered value flows back to the server under that key.
     *
     * With [scan] the client also shows a scanner icon button in the field: the
     * scanned code is written into the same page-data key, so it fills the field
     * exactly like typed input (and is carried on submit).
     */
    fun TextField(
        key: String,
        value: String = "",
        modifier: SduiModifier = Modifier,
        label: String? = null,
        validation: sdui_frontend.ui.component.Validation? = null,
        scan: Capability? = null,
    ) {
        val scanAction = scan?.let { capability ->
            CAction().apply { requestCapability(capability, resultKey = key) }
        }
        parent.children?.add(
            TopLevelWidget.editText(
                id = key,
                text = value,
                action = scanAction,
                style = modifier.toCStyle(),
                label = label,
            ).apply { this.validation = validation }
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

    /** Empty vertical space; height comes from the modifier (16dp by default). */
    fun Spacer(modifier: SduiModifier = Modifier) {
        parent.children?.add(widget(ComponentType.SPACER, ids.next("spacer"), modifier))
    }

    /** Checkbox bound to [key]; the page data receives "true"/"false". */
    fun Checkbox(key: String, label: String = "", checked: Boolean = false, modifier: SduiModifier = Modifier) {
        parent.children?.add(
            widget(ComponentType.CHECKBOX, key, modifier, label, checked.toString())
        )
    }

    /** Switch bound to [key]; the page data receives "true"/"false". */
    fun Switch(key: String, label: String = "", on: Boolean = false, modifier: SduiModifier = Modifier) {
        parent.children?.add(
            widget(ComponentType.SWITCH, key, modifier, label, on.toString())
        )
    }

    /**
     * Slider bound to [key]; data carries "min:max:value[:step]". With [step]
     * the client snaps to multiples of it (whole pieces, 10 cm of fabric...).
     */
    fun Slider(
        key: String,
        min: Float = 0f,
        max: Float = 100f,
        value: Float = min,
        label: String = "",
        step: Float? = null,
        modifier: SduiModifier = Modifier,
    ) {
        val data = "$min:$max:$value" + (step?.let { ":$it" } ?: "")
        parent.children?.add(widget(ComponentType.SLIDER, key, modifier, label, data))
    }

    /**
     * Dropdown bound to [key] with [options]; the selected string flows back under [key].
     *
     * With [applyToSelection] the chosen value is also written to every row key
     * selected in that selection group - the classic "edit all checked rows" control.
     */
    fun Dropdown(
        key: String,
        options: List<String>,
        selected: String? = null,
        label: String? = null,
        modifier: SduiModifier = Modifier,
        applyToSelection: String? = null,
    ) {
        parent.children?.add(
            widget(ComponentType.DROPDOWN, key, modifier, selected.orEmpty()).apply {
                this.label = label
                this.options = options
                this.applyToSelection = applyToSelection
            }
        )
    }

    /** Date picker bound to [key]; the value is an ISO date (yyyy-MM-dd). */
    fun DatePicker(key: String, label: String? = null, value: String = "", modifier: SduiModifier = Modifier) {
        parent.children?.add(
            widget(ComponentType.DATE, key, modifier, value).apply { this.label = label }
        )
    }

    /** Progress bar; [progress] is 0..1 (values above 1 are read as percent). */
    fun Progress(progress: Float, modifier: SduiModifier = Modifier) {
        parent.children?.add(widget(ComponentType.PROGRESS, ids.next("progress"), modifier, progress.toString()))
    }

    /** Small pill badge with short [text]. */
    fun Badge(text: String, modifier: SduiModifier = Modifier) {
        parent.children?.add(widget(ComponentType.BADGE, ids.next("badge"), modifier, text))
    }

    /** Simple bar chart; data is sent as "label=value;label=value". */
    fun BarChart(values: List<Pair<String, Float>>, modifier: SduiModifier = Modifier) =
        Chart(values, ChartType.BAR, modifier)

    /**
     * Chart of [type] (bar, line, area or pie); data is sent as
     * "label=value;label=value" and the type travels in the component label,
     * so older clients still draw a bar chart.
     */
    fun Chart(values: List<Pair<String, Float>>, type: ChartType = ChartType.BAR, modifier: SduiModifier = Modifier) {
        val data = values.joinToString(";") { (label, value) -> "$label=$value" }
        parent.children?.add(
            AppComponent(
                id = ids.next("chart"),
                type = ComponentType.CHART,
                style = modifier.toCStyle(),
                data = kotlinx.serialization.json.JsonPrimitive(data),
                label = type.name.lowercase(),
            ),
        )
    }

    /** Zoomable image: pinch/double-tap to zoom, drag to pan. */
    fun ImageZoom(url: String, modifier: SduiModifier = Modifier) {
        parent.children?.add(
            AppComponent(
                id = ids.next("image"),
                type = ComponentType.IMAGE_VIEWER,
                style = modifier.toCStyle(),
                data = kotlinx.serialization.json.JsonPrimitive(url),
            ),
        )
    }

    /** Free board whose children can be dragged around (touch, mouse, pen). */
    fun DraggableBoard(modifier: SduiModifier = Modifier, content: UiScope.() -> Unit = {}) {
        add(ComponentType.DRAGGABLE, modifier, null, content)
    }

    /** Scannable QR code for [value] (matrix generated by the server). */
    fun QrCode(value: String, modifier: SduiModifier = Modifier) {
        parent.children?.add(widget(ComponentType.QR_CODE, ids.next("qr"), modifier, qrMatrix(value)))
    }

    /** A trail of "lat,lng" points drawn as a simple route map. */
    fun MapTrail(points: List<Pair<Double, Double>>, modifier: SduiModifier = Modifier) {
        val data = points.joinToString(";") { (lat, lng) -> "$lat,$lng" }
        parent.children?.add(widget(ComponentType.MAP_TRAIL, ids.next("map"), modifier, data))
    }

    /**
     * Swipeable image carousel. Each URL becomes an IMAGE child; the client
     * shows a pager with dots and reports the current page index under [key].
     */
    fun ImageSwiper(
        images: List<String>,
        key: String? = null,
        label: String? = null,
        modifier: SduiModifier = Modifier,
    ) {
        val bound = key ?: ids.next("swiper")
        val component = AppComponent(
            id = bound,
            type = ComponentType.IMAGE_SWIPER,
            style = modifier.toCStyle(),
            label = label,
        ).apply { dataKey = bound }
        images.forEach { url ->
            component.children?.add(
                TopLevelWidget.image(id = ids.next("swiper-image"), url = url, style = null),
            )
        }
        parent.children?.add(component)
    }

    /**
     * Row of selectable chips. The chip matching the current page-data value
     * of [key] is highlighted; tapping another chip updates that value and
     * runs [onClick] (if any). Use for article versions, size/finish choices, etc.
     */
    fun ChipGroup(
        key: String,
        options: List<String>,
        selected: String? = null,
        label: String? = null,
        modifier: SduiModifier = Modifier,
        onClick: (CAction.() -> Unit)? = null,
    ) {
        parent.children?.add(
            AppComponent(
                id = key,
                type = ComponentType.CHIP_GROUP,
                action = onClick?.let { CAction().apply(it) },
                style = modifier.toCStyle(),
                data = kotlinx.serialization.json.JsonPrimitive(selected.orEmpty()),
                dataKey = key,
                label = label,
                options = options,
            ),
        )
    }

    /** Single-choice radio list bound to [key]; the choice flows back under that key. */
    fun RadioGroup(
        key: String,
        options: List<String>,
        selected: String? = null,
        label: String? = null,
        modifier: SduiModifier = Modifier,
        onClick: (CAction.() -> Unit)? = null,
    ) {
        parent.children?.add(
            AppComponent(
                id = key,
                type = ComponentType.RADIO_GROUP,
                action = onClick?.let { CAction().apply(it) },
                style = modifier.toCStyle(),
                data = kotlinx.serialization.json.JsonPrimitive(selected.orEmpty()),
                dataKey = key,
                label = label,
                options = options,
            ),
        )
    }

    /**
     * Data table: the client renders it with column tools (search, sort, pin,
     * hide, rearrange) and switch/checkbox cells; values flow back under
     * "<table id>.<row id>.<column key>" (and the selection under [selectionKey]).
     */
    fun Table(
        columns: List<sdui_frontend.ui.component.TableColumn>,
        rows: List<sdui_frontend.ui.component.TableRow>,
        selectionKey: String? = null,
        modifier: SduiModifier = Modifier,
    ) {
        val id = ids.next("table")
        parent.children?.add(
            AppComponent(
                id = id,
                type = ComponentType.TABLE,
                style = modifier.toCStyle(),
                data = sdui_frontend.plugins.pageJson.encodeToJsonElement(
                    sdui_frontend.ui.component.TableData.serializer(),
                    sdui_frontend.ui.component.TableData(columns = columns, rows = rows, selectionKey = selectionKey),
                ),
            ),
        )
    }

    /**
     * An island: this section loads [route] on its own after the page arrived,
     * showing [label] (already localised via the messages) while it waits and
     * [retryLabel] if loading fails. The rest of the page stays interactive.
     */
    fun Island(
        route: String,
        label: String = "",
        retryLabel: String? = null,
        modifier: SduiModifier = Modifier,
    ) {
        parent.children?.add(
            AppComponent(
                id = ids.next("island"),
                type = ComponentType.ISLAND,
                style = modifier.toCStyle(),
                data = kotlinx.serialization.json.JsonPrimitive(label),
                label = retryLabel,
                islandRoute = route,
            ),
        )
    }

    /** Container for [SelectableRow]s (rendered as a plain list). */
    fun SelectableList(modifier: SduiModifier = Modifier, content: UiScope.() -> Unit = {}) {
        add(ComponentType.SELECTABLE_LIST, modifier, null, content)
    }

    /**
     * One selectable row of a multi-select group: tapping toggles [key] in the
     * comma-separated [group] selection, so a dropdown with
     * [applyToSelection][Dropdown] can bulk-edit the selected rows.
     */
    fun SelectableRow(
        key: String,
        group: String,
        modifier: SduiModifier = Modifier,
        action: (CAction.() -> Unit)? = null,
        content: UiScope.() -> Unit = {},
    ) {
        val component = AppComponent(
            id = key,
            type = ComponentType.SELECTABLE_ROW,
            action = action?.let { CAction().apply(it) },
            style = modifier.toCStyle(),
            dataKey = key,
            selectGroup = group,
        )
        parent.children?.add(component)
        UiScope(component, ids).content()
    }

    /**
     * A fully custom widget: the client renders it when it registered a spec
     * for [name] (see the client's ComponentRegistry.registerCustom), otherwise
     * it shows an "update the app" placeholder. The server stays generic -
     * [name] and the children are just data, so new widgets need no protocol
     * change.
     */
    fun Custom(
        name: String,
        modifier: SduiModifier = Modifier,
        action: (CAction.() -> Unit)? = null,
        content: UiScope.() -> Unit = {},
    ) {
        val component = AppComponent(
            id = ids.next("custom"),
            type = ComponentType.CUSTOM,
            action = action?.let { CAction().apply(it) },
            style = modifier.toCStyle(),
            data = kotlinx.serialization.json.JsonPrimitive(name),
        )
        parent.children?.add(component)
        UiScope(component, ids).content()
    }

    /**
     * Photo/document capture bound to [key]: asks the client for the camera
     * capability; the saved file path flows back under [key].
     */
    fun ImageCapture(key: String, label: String = "Take photo", modifier: SduiModifier = Modifier) {
        parent.children?.add(
            widget(
                ComponentType.IMAGE_CAPTURE,
                key,
                modifier,
                label,
                action = CAction().apply { requestCapability(Capability.CAMERA, resultKey = key) },
            )
        )
    }

    private fun widget(
        type: ComponentType,
        id: String,
        modifier: SduiModifier,
        text: String = "",
        value: String? = null,
        action: CAction? = null,
    ): AppComponent = AppComponent(
        id = id,
        type = type,
        action = action,
        style = modifier.toCStyle(),
        data = kotlinx.serialization.json.JsonPrimitive(value ?: text),
        label = if (value != null) text.ifBlank { null } else null,
    )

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

/** Sets page metadata on the root component (title bar, auto-refresh, offline cache). */
fun AppComponent.pageMeta(
    title: String? = null,
    refreshSeconds: Int? = null,
    cacheSeconds: Int? = null,
): AppComponent = apply {
    this.title = title
    this.refreshSeconds = refreshSeconds
    this.cacheSeconds = cacheSeconds
}

/**
 * Conditional visibility: the client only shows this component when the
 * page-data value of [key] is set - or, with [equals], equals that value.
 * Note the value is a component id/key the user edits on the same page.
 */
fun AppComponent.visibleWhen(key: String, equals: String? = null): AppComponent = apply {
    visibleWhen = key
    visibleEquals = equals
}

/** The scannable QR matrix for [value] as rows of '0'/'1' joined by '/'. */
internal fun qrMatrix(value: String): String {
    val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(value, com.google.zxing.BarcodeFormat.QR_CODE, 0, 0)
    return (0 until matrix.height).joinToString("/") { y ->
        (0 until matrix.width).joinToString("") { x -> if (matrix.get(x, y)) "1" else "0" }
    }
}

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

/** Root-level responsive grid; see [UiScope.Grid]. */
fun Grid(
    phoneColumns: Int = 2,
    tabletColumns: Int = 3,
    expandedColumns: Int = 4,
    modifier: SduiModifier = Modifier,
    action: (CAction.() -> Unit)? = null,
    content: UiScope.() -> Unit = {},
): AppComponent = root(
    ComponentType.GRID,
    modifier,
    action,
    data = gridColumnsData(phoneColumns, tabletColumns, expandedColumns),
    content = content,
)

/** The GRID wire encoding: "phone:tablet:expanded", each clamped to 1..6. */
internal fun gridColumnsData(phoneColumns: Int, tabletColumns: Int, expandedColumns: Int): String =
    listOf(phoneColumns, tabletColumns, expandedColumns)
        .joinToString(":") { it.coerceIn(1, 6).toString() }

private fun root(
    type: ComponentType,
    modifier: SduiModifier,
    action: (CAction.() -> Unit)?,
    content: UiScope.() -> Unit,
    data: String? = null,
): AppComponent {
    val ids = IdGenerator()
    val root = AppComponent(
        id = ids.next(type.name.lowercase()),
        type = type,
        action = action?.let { CAction().apply(it) },
        style = modifier.toCStyle(),
        data = data?.let { kotlinx.serialization.json.JsonPrimitive(it) },
    )
    UiScope(root, ids).content()
    return root
}
