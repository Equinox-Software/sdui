package nyx.sdui.util

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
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

fun Modifier.applyStyle(style: CStyle?): Modifier {
    if (style == null) return this
    var result = this
    style.padding?.paddingValues()?.let { result = result.padding(it) }
    style.width?.let {
        result = if (it == FILL) result.fillMaxWidth() else result.width(it.dp)
    }
    style.height?.let {
        result = if (it == FILL) result.fillMaxHeight() else result.height(it.dp)
    }
    return result
}
