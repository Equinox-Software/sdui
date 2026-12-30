package nyx.sdui.ui

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.LocalPlatformContext
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import nyx.sdui.components.base.Component
import nyx.sdui.util.applyStyle

/**
 * Zoomable image: pinch (or trackpad) to zoom, drag to pan, double-tap to
 * toggle. The pan is clamped so the image never leaves its viewport.
 */
@Composable
internal fun ImageViewerComponent(component: Component, modifier: Modifier) {
    var zoom by remember(component.id) { mutableFloatStateOf(MIN_ZOOM) }
    var pan by remember(component.id) { mutableStateOf(Offset.Zero) }
    var viewport by remember(component.id) { mutableStateOf(IntSize.Zero) }
    val context = LocalPlatformContext.current
    val url = component.stringData()
    val model = remember(context, url) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(true)
            .build()
    }

    // The server may size the viewer; otherwise it gets a sensible default.
    val sized = if (component.style?.height == null) modifier.height(240.dp) else modifier
    Box(
        sized
            .applyStyle(component.style)
            .clipToBounds()
            .onSizeChanged { viewport = it }
            .pointerInput(component.id) {
                detectTransformGestures { _, gesturePan, gestureZoom, _ ->
                    val (nextZoom, nextPan) = transformView(zoom, pan, gestureZoom, gesturePan, viewport)
                    zoom = nextZoom
                    pan = nextPan
                }
            }
            .pointerInput(component.id) {
                detectTapGestures(
                    onDoubleTap = {
                        zoom = if (zoom > MIN_ZOOM) MIN_ZOOM else DOUBLE_TAP_ZOOM
                        pan = if (zoom == MIN_ZOOM) Offset.Zero else clampPan(pan, zoom, viewport)
                    },
                )
            },
    ) {
        SubcomposeAsyncImage(
            model = model,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            loading = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ExpressiveLoadingIndicator(Modifier.size(40.dp))
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = zoom,
                    scaleY = zoom,
                    translationX = pan.x,
                    translationY = pan.y,
                ),
        )
        // A quiet caption hint, only while the image is untouched.
        if (zoom == MIN_ZOOM) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                androidx.compose.material3.Surface(
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f),
                    shape = MaterialTheme.shapes.small,
                ) {
                    androidx.compose.material3.Text(
                        "Pinch or double-tap to zoom, drag to move",
                        Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}
