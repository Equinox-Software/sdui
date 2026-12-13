package nyx.sdui.scanner

/** Rectangle in preview pixels. */
data class OverlayRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

/**
 * Maps a barcode bounding box from upright camera-image coordinates onto a preview
 * that fills the view (FILL_CENTER, like CameraX's PreviewView default).
 */
fun mapToPreview(
    box: OverlayRect,
    imageWidth: Int,
    imageHeight: Int,
    viewWidth: Float,
    viewHeight: Float,
): OverlayRect {
    if (imageWidth <= 0 || imageHeight <= 0 || viewWidth <= 0f || viewHeight <= 0f) {
        return OverlayRect(0f, 0f, 0f, 0f)
    }
    val scale = maxOf(viewWidth / imageWidth, viewHeight / imageHeight)
    val offsetX = (viewWidth - imageWidth * scale) / 2f
    val offsetY = (viewHeight - imageHeight * scale) / 2f
    return OverlayRect(
        left = box.left * scale + offsetX,
        top = box.top * scale + offsetY,
        right = box.right * scale + offsetX,
        bottom = box.bottom * scale + offsetY,
    )
}
