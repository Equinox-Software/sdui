package nyx.sdui.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import nyx.sdui.components.base.SignatureData
import nyx.sdui.components.base.SignaturePoint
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
    val style = component.style
    when (component.type) {
        ComponentType.BOX -> Box(modifier.applyStyle(style)) {
            component.renderChildren(actions)
        }

        ComponentType.VERTICAL -> Column(modifier.applyStyle(style)) {
            component.renderChildren(actions)
        }

        ComponentType.HORIZONTAL -> Row(modifier.applyStyle(style)) {
            component.renderChildren(actions)
        }

        ComponentType.SCROLL_VERTICAL -> LazyColumn(modifier.applyStyle(style)) {
            items(component.children.orEmpty()) { child ->
                ComponentRenderer(child, actions)
            }
        }

        ComponentType.SCROLL_HORIZONTAL -> LazyRow(modifier.applyStyle(style)) {
            items(component.children.orEmpty()) { child ->
                ComponentRenderer(child, actions)
            }
        }

        ComponentType.TEXT -> Text(
            text = component.dataKey?.let(actions::pageValue) ?: component.stringData(),
            modifier = modifier.applyStyle(style),
            color = style?.color?.let(::Color) ?: Color.Unspecified,
        )

        ComponentType.EDIT_TEXT -> EditTextComponent(component, actions, modifier)

        ComponentType.IMAGE -> ImageComponent(component, modifier)

        ComponentType.BUTTON -> Button(
            onClick = { actions.onAction(component.action ?: CAction()) },
            modifier = modifier.applyStyle(style),
        ) {
            Text(component.stringData())
        }

        ComponentType.SIGNATURE -> SignaturePad(component, actions, modifier)

        ComponentType.DIVIDER -> HorizontalDivider(modifier.applyStyle(style))
    }
}

@Composable
private fun Component.renderChildren(actions: ComponentActions) {
    children.orEmpty().forEach { child ->
        ComponentRenderer(child, actions)
    }
}

@Composable
private fun EditTextComponent(component: Component, actions: ComponentActions, modifier: Modifier) {
    val defaultValue = component.data?.let { Json.decodeFromJsonElement<String>(it) }.orEmpty()
    var text by rememberSaveable(component.id) { mutableStateOf(defaultValue) }

    TextField(
        value = text,
        onValueChange = {
            text = it
            actions.onPageDataChanged(component.id, it)
        },
        modifier = modifier.applyStyle(component.style),
        label = { Text("what you enter here should appear on the next page (not yet)") },
    )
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
        loading = { CircularProgressIndicator() },
        contentDescription = null,
        modifier = modifier.applyStyle(component.style),
    )
}

private fun Component.stringData(): String = data?.let { Json.decodeFromJsonElement<String>(it) }.orEmpty()
