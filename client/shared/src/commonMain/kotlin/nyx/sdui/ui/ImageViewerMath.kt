package nyx.sdui.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize

/** Zoom limits of the image viewer. */
internal const val MIN_ZOOM = 1f
internal const val MAX_ZOOM = 5f
internal const val DOUBLE_TAP_ZOOM = 2.5f

internal fun clampZoom(zoom: Float): Float = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)

/**
 * Keeps a panned image inside its viewport: at zoom 1 there is nothing to pan,
 * at zoom 2 half the extra size may be dragged in each direction.
 */
internal fun clampPan(offset: Offset, zoom: Float, viewport: IntSize): Offset {
    val maxX = ((zoom - 1f) * viewport.width / 2f).coerceAtLeast(0f)
    val maxY = ((zoom - 1f) * viewport.height / 2f).coerceAtLeast(0f)
    // "+ 0f" normalizes -0.0 to 0.0 so equal offsets stay equal.
    return Offset(
        offset.x.coerceIn(-maxX, maxX) + 0f,
        offset.y.coerceIn(-maxY, maxY) + 0f,
    )
}

/**
 * Applies a pinch/pan gesture: zoom around the viewport centre and drag by the
 * pointer delta, always staying inside the allowed bounds.
 */
internal fun transformView(
    currentZoom: Float,
    currentPan: Offset,
    gestureZoom: Float,
    gesturePan: Offset,
    viewport: IntSize,
): Pair<Float, Offset> {
    val zoom = clampZoom(currentZoom * gestureZoom)
    val pan = clampPan(currentPan + gesturePan, zoom, viewport)
    return zoom to pan
}
