package nyx.sdui.ui

import androidx.compose.foundation.layout.IntrinsicSize

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import nyx.sdui.util.onColor
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import coil3.compose.LocalPlatformContext
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import nyx.sdui.components.base.CAction
import nyx.sdui.components.base.CStyle
import nyx.sdui.components.base.Component
import nyx.sdui.components.base.ComponentType
import nyx.sdui.components.base.errorFor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import nyx.sdui.network.sduiJson
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import nyx.sdui.components.base.SignatureData
import nyx.sdui.components.base.SignaturePoint
import nyx.sdui.hardware.Capability
import nyx.sdui.ui.component.ComponentContext
import nyx.sdui.ui.component.LocalComponentRegistry
import nyx.sdui.util.applyStyle

/** Callbacks a rendered SDUI page can trigger. */
interface ComponentActions {
    fun onPageDataChanged(id: String, value: String)
    fun onAction(action: CAction)

    /** Current page-data value for a key; read during composition so bound components update live. */
    fun pageValue(key: String): String? = null
}

@Composable
fun ComponentRenderer(
    component: Component,
    actions: ComponentActions,
    modifier: Modifier = Modifier,
) {
    if (!component.isVisible(actions)) return
    // The registry is the extension point: an app can override a built-in or
    // add a fully custom widget without modifying this library.
    val registry = LocalComponentRegistry.current
    val spec = registry.specFor(component)
    if (spec != null) {
        spec.Content(ComponentContext(component, actions, modifier, registry))
        return
    }
    if (component.type == ComponentType.CUSTOM) {
        UnsupportedComponent(component, modifier)
        return
    }
    BuiltInComponent(component, actions, modifier)
}

/** Placeholder for a CUSTOM component this app build has no renderer for. */
@Composable
private fun UnsupportedComponent(component: Component, modifier: Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(8.dp)
            .background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        Text(
            "Custom element unavailable",
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
        )
        Text(
            "This app version doesn't know '${component.stringData()}'. Please update the app.",
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun BuiltInComponent(
    component: Component,
    actions: ComponentActions,
    modifier: Modifier,
) {
    val style = component.style
    when (component.type) {
        ComponentType.BOX -> Box(
            modifier.applyStyle(style).clickableAction(component, actions),
            contentAlignment = if (style?.center == true) Alignment.Center else Alignment.TopStart,
        ) {
            component.renderChildren(actions)
        }

        ComponentType.VERTICAL -> Column(
            modifier.applyStyle(style).clickableAction(component, actions),
            verticalArrangement = Arrangement.spacedBy(style?.spacing?.dp ?: 0.dp),
        ) {
            component.children.orEmpty().forEach { child ->
                val weight = child.style?.weight
                if (weight != null) {
                    ComponentRenderer(child, actions, Modifier.weight(weight))
                } else {
                    ComponentRenderer(child, actions)
                }
            }
        }

        ComponentType.HORIZONTAL -> Row(
            modifier.applyStyle(style).clickableAction(component, actions),
            horizontalArrangement = Arrangement.spacedBy(style?.spacing?.dp ?: 0.dp),
        ) {
            component.children.orEmpty().forEach { child ->
                val weight = child.style?.weight
                if (weight != null) {
                    ComponentRenderer(child, actions, Modifier.weight(weight))
                } else {
                    ComponentRenderer(child, actions)
                }
            }
        }

        ComponentType.SCROLL_VERTICAL -> LazyColumn(
            modifier.applyStyle(style),
            verticalArrangement = Arrangement.spacedBy(style?.spacing?.dp ?: 0.dp),
        ) {
            items(component.children.orEmpty()) { child ->
                ComponentRenderer(child, actions)
            }
        }

        ComponentType.SCROLL_HORIZONTAL -> LazyRow(
            modifier.applyStyle(style),
            horizontalArrangement = Arrangement.spacedBy(style?.spacing?.dp ?: 0.dp),
        ) {
            items(component.children.orEmpty()) { child ->
                ComponentRenderer(child, actions)
            }
        }

        ComponentType.GRID -> GridComponent(component, actions, modifier)

        ComponentType.IMAGE_SWIPER -> ImageSwiperComponent(component, actions, modifier)

        ComponentType.CHIP_GROUP -> ChipGroupComponent(component, actions, modifier)

        ComponentType.TEXT -> {
            val text = component.dataKey?.let(actions::pageValue) ?: component.stringData()
            // A lone icon token (emoji or Material icon name) at icon size
            // renders as a vector icon instead of a text glyph - see SduiIcon.
            val icon = if ((style?.fontSize ?: 0) >= 20) resolveIcon(text) else null
            if (icon != null) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = modifier
                        .applyStyle(style, useBackground = false)
                        .size((style?.fontSize ?: 24).dp),
                    tint = style?.color?.let(::Color) ?: MaterialTheme.colorScheme.onSurface,
                )
            } else {
                Text(
                    text = text,
                    modifier = modifier.applyStyle(style, useBackground = false),
                    color = style?.color?.let(::Color) ?: Color.Unspecified,
                    fontSize = style?.fontSize?.sp ?: androidx.compose.ui.unit.TextUnit.Unspecified,
                    fontWeight = if (style?.bold == true) FontWeight.Bold else null,
                    // A server font size used to keep the theme's 24sp line height and
                    // 0.5sp tracking, so small captions looked double spaced. Scale
                    // both with the size instead.
                    lineHeight = style?.fontSize?.let { (it * TEXT_LINE_HEIGHT).sp }
                        ?: androidx.compose.ui.unit.TextUnit.Unspecified,
                    letterSpacing = style?.fontSize?.let { if (it >= 18) 0.sp else 0.1.sp }
                        ?: androidx.compose.ui.unit.TextUnit.Unspecified,
                )
            }
        }

        ComponentType.EDIT_TEXT -> EditTextComponent(component, actions, modifier)

        ComponentType.IMAGE -> ImageComponent(component, modifier)

        ComponentType.BUTTON -> {
            val container = style?.color?.let(::Color)
            Button(
                onClick = { actions.onAction(component.action ?: CAction()) },
                modifier = modifier.applyStyle(style, useBackground = false),
                colors = if (container != null) {
                    ButtonDefaults.buttonColors(containerColor = container, contentColor = container.onColor())
                } else {
                    ButtonDefaults.buttonColors()
                },
                shape = style?.corner?.let { RoundedCornerShape(it.dp) } ?: ButtonDefaults.shape,
            ) {
                Text(
                    component.stringData(),
                    fontSize = style?.fontSize?.sp ?: androidx.compose.ui.unit.TextUnit.Unspecified,
                    fontWeight = if (style?.bold == true) FontWeight.Bold else null,
                )
            }
        }

        ComponentType.SIGNATURE -> SignaturePad(component, actions, modifier)

        ComponentType.DIVIDER -> HorizontalDivider(modifier.applyStyle(style, useBackground = false))

        ComponentType.CHECKBOX -> ToggleComponent(component, actions, modifier, switch = false)

        ComponentType.SWITCH -> ToggleComponent(component, actions, modifier, switch = true)

        ComponentType.SLIDER -> SliderComponent(component, actions, modifier)

        ComponentType.DROPDOWN -> DropdownComponent(component, actions, modifier)

        ComponentType.DATE -> DateComponent(component, actions, modifier)

        ComponentType.PROGRESS -> {
            val raw = component.stringData().toFloatOrNull() ?: 0f
            val fraction = (if (raw > 1f) raw / 100f else raw).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { fraction },
                modifier = modifier.applyStyle(style, useBackground = false).fillMaxWidth(),
            )
        }

        ComponentType.BADGE -> BadgeComponent(component, modifier)

        ComponentType.CHART -> BarChartComponent(component, modifier)

        ComponentType.QR_CODE -> QrCodeComponent(component, modifier)

        ComponentType.MAP_TRAIL -> MapTrailComponent(component, modifier)

        ComponentType.IMAGE_CAPTURE -> ImageCaptureComponent(component, actions, modifier)

        ComponentType.SPACER -> Box(
            modifier
                .applyStyle(style, useBackground = false)
                .height((style?.height?.takeIf { it > 0 } ?: 16).dp)
                .fillMaxWidth(),
        )

        // Server-only types without a dedicated widget render as their children.
        ComponentType.SELECTABLE_LIST, ComponentType.SELECTABLE_ROW -> Box(
            modifier.applyStyle(style).clickableAction(component, actions),
        ) { component.renderChildren(actions) }

        ComponentType.CUSTOM -> UnsupportedComponent(component, modifier)
    }
}

/**
 * Responsive grid: children reflow into as many columns as the available
 * width allows, per the server's "phone:tablet:expanded" counts (see
 * [resolveGridColumns]). Rendered as chunked rows (not a lazy grid) so it
 * composes inside a LazyColumn like every other layout.
 */
@Composable
private fun GridComponent(component: Component, actions: ComponentActions, modifier: Modifier) {
    BoxWithConstraints(
        modifier.applyStyle(component.style).clickableAction(component, actions),
    ) {
        val columns = resolveGridColumns(component.stringData(), maxWidth.value)
        val gap = component.style?.spacing?.dp ?: 12.dp
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            component.children.orEmpty().chunked(columns).forEach { rowChildren ->
                // Cards in one row get the height of the tallest one, so tiles
                // with a longer description don't leave a ragged grid. Intrinsic
                // measurement is only safe for plain layouts (subcomposing
                // children like lazy lists or nested grids would crash).
                val equalHeights = rowChildren.all { it.isIntrinsicSafe() }
                Row(
                    modifier = if (equalHeights) Modifier.height(IntrinsicSize.Max) else Modifier,
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    rowChildren.forEach { child ->
                        Box(if (equalHeights) Modifier.weight(1f).fillMaxHeight() else Modifier.weight(1f)) {
                            ComponentRenderer(
                                child,
                                actions,
                                if (equalHeights) Modifier.fillMaxWidth().fillMaxHeight() else Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    repeat(columns - rowChildren.size) { Box(Modifier.weight(1f)) {} }
                }
            }
        }
    }
}

/**
 * Swipeable image carousel. The server sends images as IMAGE children; dots
 * show the current page and the index is reported under the component's dataKey
 * so a page can react to which photo is being viewed.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ImageSwiperComponent(component: Component, actions: ComponentActions, modifier: Modifier) {
    val images = component.children.orEmpty().filter { it.type == ComponentType.IMAGE }
    if (images.isEmpty()) return
    val key = component.dataKey ?: component.id
    val state = rememberPagerState(initialPage = 0) { images.size }
    val scope = rememberCoroutineScope()

    LaunchedEffect(state.currentPage) {
        actions.onPageDataChanged(key, state.currentPage.toString())
    }

    Column(modifier.applyStyle(component.style, useBackground = false)) {
        HorizontalPager(
            state = state,
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .clip(RoundedCornerShape(component.style?.corner ?: 16)),
        ) { page ->
            ImageComponent(images[page], Modifier.fillMaxSize())
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            repeat(images.size) { index ->
                val active = index == state.currentPage
                Box(
                    Modifier
                        .padding(2.dp)
                        .size(if (active) 10.dp else 7.dp)
                        .clip(CircleShape)
                        .background(
                            if (active) androidx.compose.material3.MaterialTheme.colorScheme.primary
                            else androidx.compose.material3.MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                        )
                        .clickable { scope.launch { state.animateScrollToPage(index) } },
                )
            }
        }
        component.label?.let { caption ->
            Text(
                caption,
                Modifier.fillMaxWidth().padding(top = 4.dp),
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp,
            )
        }
    }
}

/** Selectable chips; the option matching the bound page-data value is highlighted. */
@Composable
private fun ChipGroupComponent(component: Component, actions: ComponentActions, modifier: Modifier) {
    val bound = component.dataKey ?: component.id
    val options = component.options.orEmpty()
    var current = actions.pageValue(bound) ?: component.stringData()
    if (current !in options) current = options.firstOrNull().orEmpty()

    // Report the displayed selection even before the user taps a chip, so a
    // carried "chip=..." intent sends the value the page showed as selected.
    if (current.isNotEmpty()) {
        LaunchedEffect(bound, current) { actions.onPageDataChanged(bound, current) }
    }

    Row(
        modifier
            .applyStyle(component.style, useBackground = false)
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            FilterChip(
                selected = option == current,
                onClick = {
                    actions.onPageDataChanged(bound, option)
                    component.action?.let(actions::onAction)
                },
                label = { Text(option) },
            )
        }
    }
}

/** Client-side conditional: hidden until the bound page-data value matches. */
private fun Component.isVisible(actions: ComponentActions): Boolean {
    val key = visibleWhen ?: return true
    val value = actions.pageValue(key)
    return if (visibleEquals != null) {
        value == visibleEquals
    } else {
        !value.isNullOrEmpty() && value != "false"
    }
}

/** Makes a whole container tappable when the server attached an action to it. */
private fun Modifier.clickableAction(component: Component, actions: ComponentActions): Modifier =
    component.action?.let { action -> clickable { actions.onAction(action) } } ?: this

@Composable
private fun Component.renderChildren(actions: ComponentActions) {
    children.orEmpty().forEach { child ->
        ComponentRenderer(child, actions)
    }
}

@Composable
private fun EditTextComponent(component: Component, actions: ComponentActions, modifier: Modifier) {
    val defaultValue = component.data?.let { Json.decodeFromJsonElement<String>(it) }.orEmpty()
    var text by rememberSaveable(component.id) { mutableStateOf(actions.pageValue(component.id) ?: defaultValue) }
    var touched by rememberSaveable(component.id) { mutableStateOf(false) }
    // Untouched prefilled fields must still be carried on submit (e.g. the
    // customer edit form); empty defaults need no report - absent reads as "".
    LaunchedEffect(component.id) {
        if (text.isNotEmpty()) actions.onPageDataChanged(component.id, text)
    }
    // Values written from outside (a scan result, a capability result, another
    // widget) land in page data under this field's key: mirror them into the
    // field, so scanning fills it in exactly like typing would.
    val externalValue = actions.pageValue(component.id)
    LaunchedEffect(externalValue) {
        if (externalValue != null && externalValue != text) {
            text = externalValue
            touched = true
        }
    }
    val error = if (touched) component.validation?.errorFor(text) else null
    val errorText = error
    // A field can offer scanning itself: the server attaches a BARCODE_SCANNER
    // request (resultKey = field id), so the scan fills this field via page data.
    val scanAction = component.action?.takeIf { it.request?.capability == Capability.BARCODE_SCANNER }

    TextField(
        value = text,
        onValueChange = {
            text = it
            touched = true
            actions.onPageDataChanged(component.id, it)
        },
        modifier = modifier.applyStyle(component.style),
        label = { Text(component.label ?: component.id.replaceFirstChar { it.uppercase() }) },
        isError = error != null,
        supportingText = errorText?.let { { Text(errorText, color = androidx.compose.material3.MaterialTheme.colorScheme.error) } },
        trailingIcon = scanAction?.let { action ->
            {
                IconButton(onClick = { actions.onAction(action) }) {
                    Icon(androidx.compose.material.icons.Icons.Filled.QrCodeScanner, contentDescription = "Scan")
                }
            }
        },
        singleLine = true,
    )
}

@Composable
private fun ToggleComponent(component: Component, actions: ComponentActions, modifier: Modifier, switch: Boolean) {
    val bound = component.dataKey ?: component.id
    val initial = actions.pageValue(bound)?.toBooleanStrictOrNull()
        ?: component.stringData().toBooleanStrictOrNull()
        ?: false
    var checked by rememberSaveable(component.id) { mutableStateOf(initial) }
    // Report the server-provided default so an untouched toggle is carried too.
    LaunchedEffect(bound) { actions.onPageDataChanged(bound, checked.toString()) }
    val label = component.label.orEmpty().ifBlank { component.stringData().takeIf { it != "true" && it != "false" }.orEmpty() }

    Row(
        modifier.applyStyle(component.style, useBackground = false),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (switch) {
            Switch(
                checked = checked,
                onCheckedChange = {
                    checked = it
                    actions.onPageDataChanged(bound, it.toString())
                },
            )
        } else {
            Checkbox(
                checked = checked,
                onCheckedChange = {
                    checked = it
                    actions.onPageDataChanged(bound, it.toString())
                },
            )
        }
        if (label.isNotEmpty()) {
            Text(label, Modifier.clickable {
                checked = !checked
                actions.onPageDataChanged(bound, checked.toString())
            })
        }
    }
}

@Composable
private fun SliderComponent(component: Component, actions: ComponentActions, modifier: Modifier) {
    val bound = component.dataKey ?: component.id
    val parts = component.stringData().split(":").map { it.toFloatOrNull() }
    val min = parts.getOrNull(0) ?: 0f
    val max = parts.getOrNull(1) ?: 100f
    val initial = actions.pageValue(bound)?.toFloatOrNull()
        ?: parts.getOrNull(2)
        ?: min
    var value by rememberSaveable(component.id) { mutableStateOf(initial.coerceIn(min, max)) }
    // Report the server-provided default so an untouched slider is carried too.
    LaunchedEffect(bound) { actions.onPageDataChanged(bound, formatNumber(value)) }

    Column(modifier.applyStyle(component.style, useBackground = false)) {
        val label = component.label.orEmpty()
        if (label.isNotEmpty() || value % 1f != 0f) {
            Text(if (label.isNotEmpty()) "$label: ${formatNumber(value)}" else formatNumber(value))
        }
        Slider(
            value = value,
            onValueChange = { newValue ->
                value = newValue
                actions.onPageDataChanged(bound, formatNumber(newValue))
            },
            valueRange = min..max,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun formatNumber(value: Float): String =
    if (value % 1f == 0f) value.toInt().toString() else value.toString()

@Composable
private fun DropdownComponent(component: Component, actions: ComponentActions, modifier: Modifier) {
    val bound = component.dataKey ?: component.id
    val options = component.options.orEmpty()
    var selected by rememberSaveable(component.id) {
        mutableStateOf(actions.pageValue(bound) ?: component.stringData())
    }
    var expanded by remember { mutableStateOf(false) }
    // Report the displayed selection even before the user opens the dropdown,
    // so a carried intent sends the value the page showed as selected.
    LaunchedEffect(bound) {
        if (selected.isNotEmpty()) actions.onPageDataChanged(bound, selected)
    }

    Box(modifier.applyStyle(component.style, useBackground = false)) {
        TextButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text(
                when {
                    component.label != null && selected.isEmpty() -> "${component.label} ▾"
                    selected.isNotEmpty() -> "$selected ▾"
                    else -> "Select ▾"
                },
                modifier = Modifier.weight(1f),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        selected = option
                        expanded = false
                        actions.onPageDataChanged(bound, option)
                    },
                )
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun DateComponent(component: Component, actions: ComponentActions, modifier: Modifier) {
    val bound = component.dataKey ?: component.id
    var value by rememberSaveable(component.id) {
        mutableStateOf(actions.pageValue(bound) ?: component.stringData())
    }
    var showPicker by remember { mutableStateOf(false) }
    // Report a server-prefilled date even before the picker is touched.
    LaunchedEffect(bound) {
        if (value.isNotEmpty()) actions.onPageDataChanged(bound, value)
    }

    Column(modifier.applyStyle(component.style, useBackground = false)) {
        TextButton(onClick = { showPicker = true }, modifier = Modifier.fillMaxWidth()) {
            Text(
                (component.label?.let { "$it: " }.orEmpty()) +
                    value.ifEmpty { "Pick a date" },
                modifier = Modifier.weight(1f),
            )
            Icon(
                androidx.compose.material.icons.Icons.Filled.CalendarMonth,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
    }
    if (showPicker) {
        val pickerState = androidx.compose.material3.rememberDatePickerState(
            initialSelectedDateMillis = isoDateToMillis(value),
        )
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        value = millisToIsoDate(millis)
                        actions.onPageDataChanged(bound, value)
                    }
                    showPicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text("Cancel") }
            },
        ) {
            androidx.compose.material3.DatePicker(state = pickerState)
        }
    }
}

/** Days from 1970-01-01 to y-m-d (Howard Hinnant's algorithm, pure Kotlin). */
private fun daysFromCivil(yIn: Int, month: Int, d: Int): Long {
    val y = if (month <= 2) yIn - 1 else yIn
    val era = if (y >= 0) y / 400 else (y - 399) / 400
    val yoe = y - era * 400
    val mp = (month + 9) % 12
    val doy = (153 * mp + 2) / 5 + d - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era * 146097L + doe - 719468L
}

private fun isoDateToMillis(iso: String): Long? {
    val parts = iso.split("-").map { it.toIntOrNull() }
    if (parts.size != 3 || parts.any { it == null }) return null
    val days = daysFromCivil(parts[0]!!, parts[1]!!, parts[2]!!)
    return days * 86_400_000L
}

private fun millisToIsoDate(millis: Long): String {
    var z = millis / 86_400_000L + 719468L
    val era = if (z >= 0) z / 146097L else (z - 146096L) / 146097L
    val doe = (z - era * 146097L).toInt()
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
    var y = yoe + (era * 400).toInt()
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = if (mp < 10) mp + 3 else mp - 9
    if (m <= 2) y++
    fun pad(value: Int, width: Int) = value.toString().padStart(width, '0')
    return "${pad(y, 4)}-${pad(m, 2)}-${pad(d, 2)}"
}

@Composable
private fun BadgeComponent(component: Component, modifier: Modifier) {
    Box(
        modifier
            .applyStyle(component.style, useBackground = false)
            .background(androidx.compose.material3.MaterialTheme.colorScheme.primary, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            component.stringData(),
            color = androidx.compose.material3.MaterialTheme.colorScheme.onPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun BarChartComponent(component: Component, modifier: Modifier) {
    val bars = component.stringData().split(";").mapNotNull { entry ->
        val parts = entry.split("=", limit = 2)
        val value = parts.getOrNull(1)?.toFloatOrNull() ?: return@mapNotNull null
        parts[0] to value
    }
    val maxValue = bars.maxOfOrNull { it.second }?.takeIf { it > 0f } ?: 1f
    val primary = androidx.compose.material3.MaterialTheme.colorScheme.primary

    Row(
        modifier.applyStyle(component.style, useBackground = false).fillMaxWidth().height(170.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        bars.forEach { (label, value) ->
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom,
            ) {
                Box(
                    Modifier
                        .width(36.dp)
                        .height((120f * value / maxValue).coerceAtLeast(2f).dp)
                        .background(primary, RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)),
                )
                Text(
                    label,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Text(
                    formatNumber(value),
                    fontSize = 11.sp,
                    color = Color.Gray,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun QrCodeComponent(component: Component, modifier: Modifier) {
    val rows = component.stringData().split("/")
    val columns = rows.maxOfOrNull { it.length } ?: 0
    if (rows.isEmpty() || columns == 0) return
    val size = component.style?.width?.takeIf { it > 0 } ?: 200

    // White quiet zone + black modules, drawn by the server-generated matrix.
    Canvas(
        modifier
            .applyStyle(component.style, useBackground = false)
            .padding(12.dp)
            .background(Color.White)
            .width(size.dp)
            .height(size.dp),
    ) {
        val cellW = this.size.width / columns
        val cellH = this.size.height / rows.size
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, cell ->
                if (cell == '1') {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset(x * cellW, y * cellH),
                        size = androidx.compose.ui.geometry.Size(cellW, cellH),
                    )
                }
            }
        }
    }
}

@Composable
private fun MapTrailComponent(component: Component, modifier: Modifier) {
    val points = component.stringData().split(";").mapNotNull { entry ->
        val parts = entry.split(",")
        val lat = parts.getOrNull(0)?.toDoubleOrNull() ?: return@mapNotNull null
        val lng = parts.getOrNull(1)?.toDoubleOrNull() ?: return@mapNotNull null
        lat to lng
    }
    if (points.isEmpty()) return
    val minLat = points.minOf { it.first }
    val maxLat = points.maxOf { it.first }
    val minLng = points.minOf { it.second }
    val maxLng = points.maxOf { it.second }
    val primary = androidx.compose.material3.MaterialTheme.colorScheme.primary

    Canvas(
        modifier
            .applyStyle(component.style, useBackground = false)
            .fillMaxWidth()
            .height(180.dp)
            .background(Color(0xFFE9EEF2), RoundedCornerShape(16.dp)),
    ) {
        val canvasWidth = size.width
        val canvasHeight = size.height
        fun offsetFor(lat: Double, lng: Double): Offset {
            val spanLat = (maxLat - minLat).takeIf { it > 0.0 } ?: 1.0
            val spanLng = (maxLng - minLng).takeIf { it > 0.0 } ?: 1.0
            val padX = canvasWidth * 0.08f
            val padY = canvasHeight * 0.08f
            val x = padX + ((lng - minLng) / spanLng).toFloat() * (canvasWidth - 2 * padX)
            val y = padY + ((maxLat - lat) / spanLat).toFloat() * (canvasHeight - 2 * padY)
            return Offset(x, y)
        }
        val offsets = points.map { (lat, lng) -> offsetFor(lat, lng) }
        for (index in 1 until offsets.size) {
            drawLine(primary, offsets[index - 1], offsets[index], strokeWidth = 5f)
        }
        offsets.forEachIndexed { index, offset ->
            val color = when (index) {
                0 -> Color(0xFF2E7D32)
                offsets.lastIndex -> Color(0xFFB3261E)
                else -> primary
            }
            drawCircle(color, radius = 9f, center = offset)
            drawCircle(Color.White, radius = 4f, center = offset)
        }
    }
}

@Composable
private fun ImageCaptureComponent(component: Component, actions: ComponentActions, modifier: Modifier) {
    val bound = component.dataKey ?: component.id
    val captured = actions.pageValue(bound)
    Column(
        modifier.applyStyle(component.style, useBackground = false),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Button(onClick = { actions.onAction(component.action ?: CAction()) }) {
            Text("📷 " + component.stringData().ifEmpty { "Take photo" })
        }
        if (!captured.isNullOrEmpty()) {
            Text("✓ Photo captured")
        }
    }
}

@Composable
private fun SignaturePad(component: Component, actions: ComponentActions, modifier: Modifier) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    fun publish() {
        val width = canvasSize.width.takeIf { it > 0 } ?: 1
        val height = canvasSize.height.takeIf { it > 0 } ?: 1
        val data = SignatureData(
            width = width,
            height = height,
            strokes = strokes.map { stroke ->
                stroke.map { point ->
                    SignaturePoint(
                        x = (point.x / width).coerceIn(0f, 1f),
                        y = (point.y / height).coerceIn(0f, 1f),
                    )
                }
            },
        )
        actions.onPageDataChanged(component.id, sduiJson.encodeToString(data))
    }

    Column(modifier.applyStyle(component.style)) {
        component.data?.let { Text(Json.decodeFromJsonElement<String>(it)) }
        Canvas(
            Modifier
                .testTag(component.id)
                .fillMaxWidth()
                .height(160.dp)
                .background(Color.White)
                .border(1.dp, Color.Gray)
                .onSizeChanged { canvasSize = it }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset -> currentStroke = listOf(offset) },
                        onDrag = { change, _ ->
                            change.consume()
                            currentStroke = currentStroke + change.position
                        },
                        onDragEnd = {
                            if (currentStroke.size > 1) strokes.add(currentStroke)
                            currentStroke = emptyList()
                            publish()
                        },
                        onDragCancel = {
                            currentStroke = emptyList()
                        },
                    )
                },
        ) {
            (strokes + listOf(currentStroke)).forEach { stroke ->
                if (stroke.size < 2) return@forEach
                val path = Path().apply {
                    moveTo(stroke.first().x, stroke.first().y)
                    stroke.drop(1).forEach { lineTo(it.x, it.y) }
                }
                drawPath(path, Color.Black, style = Stroke(width = 3f))
            }
        }
        TextButton(
            onClick = {
                strokes.clear()
                currentStroke = emptyList()
                publish()
            },
        ) {
            Text("Clear")
        }
    }
}

@Composable
private fun ImageComponent(component: Component, modifier: Modifier) {
    val context = LocalPlatformContext.current
    SubcomposeAsyncImage(
        model = ImageRequest.Builder(context)
            .data(component.stringData())
            .crossfade(true)
            .build(),
        loading = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ExpressiveLoadingIndicator(Modifier.size(40.dp))
            }
        },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.applyStyle(component.style),
    )
}

private const val TEXT_LINE_HEIGHT = 1.35f

private val INTRINSIC_SAFE_TYPES = setOf(
    ComponentType.BOX,
    ComponentType.VERTICAL,
    ComponentType.HORIZONTAL,
    ComponentType.TEXT,
    ComponentType.BUTTON,
    ComponentType.DIVIDER,
    ComponentType.SPACER,
)

private fun Component.isIntrinsicSafe(): Boolean =
    type in INTRINSIC_SAFE_TYPES && children.orEmpty().all { it.isIntrinsicSafe() }
