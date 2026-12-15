package nyx.sdui.util

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import nyx.sdui.components.base.CStyle
import nyx.sdui.components.base.FILL

/**
 * Interprets the padding list the server sends: 1 value = all sides,
 * 2 values = vertical/horizontal, 4 values = start/top/end/bottom.
 */
fun List<Int>.paddingValues(): PaddingValues = when (size) {
    1 -> PaddingValues(all = get(0).dp)
    2 -> PaddingValues(horizontal = get(1).dp, vertical = get(0).dp)
    4 -> PaddingValues(start = get(0).dp, top = get(1).dp, end = get(2).dp, bottom = get(3).dp)
    else -> error("Padding can only be for 1, 2 or 4 directions, but was $this.")
}

/**
 * Applies a server style: background [CStyle.color] (with optional corner radius)
 * first so it covers the padding, then padding and explicit size.
 * Pass [useBackground] = false where the color means something else (text color, button).
 *
 * [onClick], when given, is attached after the background but before the
 * padding - so the press indication covers the whole card instead of only the
 * inner content rectangle.
 */
fun Modifier.applyStyle(style: CStyle?, useBackground: Boolean = true, onClick: (() -> Unit)? = null): Modifier {
    if (style == null) {
        return if (onClick != null) clickable(onClick = onClick) else this
    }
    var result = this
    val shape = style.corner?.let { RoundedCornerShape(it.dp) }
    if (shape != null) result = result.clip(shape)
    if (useBackground) {
        style.color?.let { argb ->
            result = if (shape != null) result.background(Color(argb), shape) else result.background(Color(argb))
        }
    }
    onClick?.let { result = result.clickable(onClick = it) }
    style.padding?.paddingValues()?.let { result = result.padding(it) }
    style.width?.let {
        result = if (it == FILL) result.fillMaxWidth() else result.width(it.dp)
    }
    style.height?.let {
        result = if (it == FILL) result.fillMaxHeight() else result.height(it.dp)
    }
    return result
}

/** Readable content color on a colored background: dark on light fills, white on dark ones. */
fun Color.onColor(): Color {
    val luminance = 0.299 * red + 0.587 * green + 0.114 * blue
    return if (luminance > 0.6) Color(0xFF1C1B1F) else Color.White
}
