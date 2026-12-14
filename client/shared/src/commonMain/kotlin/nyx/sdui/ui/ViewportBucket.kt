package nyx.sdui.ui

/**
 * Window size class of the area the app is drawn in (Material-style width
 * breakpoints): compact < 600dp (phones), medium 600-839dp (tablets,
 * foldables, small windows), expanded >= 840dp (tablets landscape, desktop,
 * wide web windows).
 *
 * The bucket drives responsive behaviour on both sides: the client resolves
 * `GRID` column counts locally, and sends the bucket in the `X-SDUI-Viewport`
 * header so the server can restructure pages (e.g. two-pane layouts) on
 * wider screens. See `resolveGridColumns`.
 */
enum class ViewportBucket(val wireValue: String) {
    COMPACT("compact"),
    MEDIUM("medium"),
    EXPANDED("expanded"),
    ;

    companion object {
        const val MEDIUM_MIN_WIDTH_DP = 600f
        const val EXPANDED_MIN_WIDTH_DP = 840f

        fun fromWidthDp(widthDp: Float): ViewportBucket = when {
            widthDp >= EXPANDED_MIN_WIDTH_DP -> EXPANDED
            widthDp >= MEDIUM_MIN_WIDTH_DP -> MEDIUM
            else -> COMPACT
        }

        fun fromWireValue(value: String?): ViewportBucket =
            entries.firstOrNull { it.wireValue == value?.trim()?.lowercase() } ?: COMPACT
    }
}

/** Fallback cell width when a GRID sends no usable column counts. */
const val GRID_MIN_CELL_WIDTH_DP = 180f

/** Most columns a GRID may use, whatever the server asks for. */
const val GRID_MAX_COLUMNS = 6

/**
 * Resolves how many columns a `GRID` uses at [widthDp]. The server encodes
 * the wish per size class as `"phone:tablet:expanded"` (e.g. `"2:3:4"`);
 * missing steps inherit the previous one, out-of-range values are clamped,
 * and blank/invalid data falls back to sizing cells of at least
 * [GRID_MIN_CELL_WIDTH_DP].
 */
fun resolveGridColumns(data: String, widthDp: Float): Int {
    val parts = data.split(":").map { it.trim().toIntOrNull()?.coerceIn(1, GRID_MAX_COLUMNS) }
    val compact = parts.getOrNull(0)
    val medium = parts.getOrNull(1) ?: compact
    val expanded = parts.getOrNull(2) ?: medium ?: compact
    return when (ViewportBucket.fromWidthDp(widthDp)) {
        ViewportBucket.COMPACT -> compact ?: estimateGridColumns(widthDp)
        ViewportBucket.MEDIUM -> medium ?: estimateGridColumns(widthDp)
        ViewportBucket.EXPANDED -> expanded ?: estimateGridColumns(widthDp)
    }
}

private fun estimateGridColumns(widthDp: Float): Int =
    if (widthDp.isFinite() && widthDp > 0f) {
        (widthDp / GRID_MIN_CELL_WIDTH_DP).toInt().coerceIn(1, GRID_MAX_COLUMNS)
    } else {
        1
    }
