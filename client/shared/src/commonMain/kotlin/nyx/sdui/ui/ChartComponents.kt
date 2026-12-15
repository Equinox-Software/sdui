package nyx.sdui.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import nyx.sdui.components.base.Component
import nyx.sdui.util.applyStyle

/**
 * Draws a CHART component: bars (default), line, area or pie - the type comes
 * from the component label. Hovering (or pressing on touch) a value shows a
 * small hint with its label and value.
 */
@Composable
internal fun ChartComponent(component: Component, modifier: Modifier) {
    val chart = remember(component.data, component.label) {
        ChartData.parse(component.stringData(), component.label)
    } ?: return
    var hovered by remember(component.id) { mutableStateOf<Int?>(null) }
    val primary = MaterialTheme.colorScheme.primary

    Column(modifier.applyStyle(component.style, useBackground = false).fillMaxWidth()) {
        Box(Modifier.fillMaxWidth()) {
            when (chart.type) {
                ChartType.BAR -> BarChart(chart, primary, onHover = { hovered = it })
                ChartType.LINE -> LineChart(chart, primary, area = false, onHover = { hovered = it })
                ChartType.AREA -> LineChart(chart, primary, area = true, onHover = { hovered = it })
                ChartType.PIE -> PieChart(chart, primary)
            }
            hovered?.let { index ->
                chart.entries.getOrNull(index)?.let { entry ->
                    Surface(
                        Modifier.align(Alignment.TopCenter),
                        shape = RoundedCornerShape(8.dp),
                        tonalElevation = 3.dp,
                        shadowElevation = 3.dp,
                    ) {
                        Text(
                            "${entry.label}: ${formatChartValue(entry.value)}",
                            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

private fun formatChartValue(value: Float): String =
    if (value % 1f == 0f) value.toInt().toString() else value.toString()

/** Maps a pointer x position to the index of the bar/point it is over. */
private fun Modifier.hoverIndexes(count: Int, onHover: (Int?) -> Unit): Modifier =
    pointerInput(count) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent()
                if (event.type == PointerEventType.Exit) {
                    onHover(null)
                } else {
                    val x = event.changes.firstOrNull()?.position?.x
                    if (x != null && size.width > 0) {
                        onHover(((x / size.width) * count).toInt().coerceIn(0, count - 1))
                    }
                }
            }
        }
    }

@Composable
private fun BarChart(chart: ChartData, primary: Color, onHover: (Int?) -> Unit) {
    val maxValue = chart.maxValue
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .hoverIndexes(chart.entries.size, onHover),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            chart.entries.forEach { entry ->
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Box(
                        Modifier
                            .width(36.dp)
                            .height((110f * entry.value / maxValue).coerceAtLeast(2f).dp)
                            .background(primary, RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)),
                    )
                    Text(
                        formatChartValue(entry.value),
                        fontSize = 11.sp,
                        color = Color.Gray,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        ChartLabels(chart)
    }
}

@Composable
private fun LineChart(chart: ChartData, primary: Color, area: Boolean, onHover: (Int?) -> Unit) {
    val maxValue = chart.maxValue
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(150.dp)
            .hoverIndexes(chart.entries.size, onHover),
    ) {
        val count = chart.entries.size
        val stepX = if (count > 1) size.width / (count - 1) else size.width
        val points = chart.entries.mapIndexed { index, entry ->
            Offset(index * stepX, size.height - (entry.value / maxValue) * size.height)
        }
        if (area && points.size > 1) {
            val fill = Path().apply {
                moveTo(points.first().x, size.height)
                points.forEach { lineTo(it.x, it.y) }
                lineTo(points.last().x, size.height)
                close()
            }
            drawPath(fill, primary.copy(alpha = 0.18f))
        }
        for (index in 1 until points.size) {
            drawLine(primary, points[index - 1], points[index], strokeWidth = 4f)
        }
        points.forEach { drawCircle(primary, radius = 6f, center = it) }
    }
    ChartLabels(chart)
}

@Composable
private fun PieChart(chart: ChartData, primary: Color) {
    val colors = sliceColors(primary)
    Column(Modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            val diameter = minOf(size.width, size.height)
            var startAngle = -90f
            chart.entries.forEachIndexed { index, entry ->
                val sweep = chart.fraction(entry) * 360f
                drawArc(
                    color = colors[index % colors.size],
                    startAngle = startAngle,
                    sweepAngle = sweep,
                    useCenter = true,
                    topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f),
                    size = androidx.compose.ui.geometry.Size(diameter, diameter),
                )
                startAngle += sweep
            }
        }
        chart.entries.forEachIndexed { index, entry ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.size(10.dp).background(colors[index % colors.size], CircleShape))
                Text(entry.label, Modifier.weight(1f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formatChartValue(entry.value), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun sliceColors(primary: Color): List<Color> = listOf(
    primary,
    MaterialTheme.colorScheme.tertiary,
    MaterialTheme.colorScheme.secondary,
    primary.copy(alpha = 0.55f),
    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f),
    MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f),
)

@Composable
private fun ChartLabels(chart: ChartData) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        chart.entries.forEach { entry ->
            Text(
                entry.label,
                Modifier.weight(1f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}
