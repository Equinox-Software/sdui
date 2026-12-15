package nyx.sdui.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Material 3 Expressive-style loading indicator: a filled shape that slowly
 * rotates while morphing star -> semicircle -> circle -> rounded square.
 *
 * The built-in expressive LoadingIndicator is internal in the multiplatform
 * Material3 port this app builds against, so this is a small local
 * implementation of the same idea (polar radius profiles, interpolated
 * with a smoothstep, drawn as a smoothed closed path).
 */
@Composable
fun ExpressiveLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val transition = rememberInfiniteTransition(label = "expressiveLoading")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(TRANSITION_MS, easing = LinearEasing)),
        label = "phase",
    )
    val shapes = remember { SHAPE_PROFILES }
    Canvas(modifier.size(48.dp)) {
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val base = minOf(size.width, size.height) / 2f
        val segment = phase * shapes.size
        val from = segment.toInt() % shapes.size
        val to = (from + 1) % shapes.size
        val local = segment - segment.toInt()
        val eased = local * local * (3f - 2f * local)
        // A quarter turn per morph step, continuous across the cycle.
        val rotation = segment * (PI / 2f).toFloat()
        val samples = shapes[from].size
        val points = List(samples) { i ->
            val theta = i * (2f * PI / samples).toFloat()
            val radius = shapes[from][i] + (shapes[to][i] - shapes[from][i]) * eased
            val angle = theta + rotation
            Offset(
                centerX + base * radius * cos(angle),
                centerY + base * radius * sin(angle),
            )
        }
        val path = Path()
        val firstMid = midpoint(points.last(), points.first())
        path.moveTo(firstMid.x, firstMid.y)
        for (i in points.indices) {
            val point = points[i]
            val mid = midpoint(point, points[(i + 1) % samples])
            path.quadraticBezierTo(point.x, point.y, mid.x, mid.y)
        }
        path.close()
        drawPath(path, color)
    }
}

private fun midpoint(a: Offset, b: Offset) = Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)

private const val TRANSITION_MS = 2800
private const val SAMPLES = 48

/** Radius profiles (relative to the half-size) sampled around the circle. */
private val SHAPE_PROFILES: List<FloatArray> = listOf(
    // Four-point star: full radius on the axes, pinched at the diagonals.
    profile { theta -> 0.52f + 0.48f * abs(cos(2f * theta)).pow(0.65f) },
    // Semicircle: full upper half, collapsing to the center at the bottom.
    profile { theta -> if (sin(theta) <= 0f) 1f else 1f - sin(theta) },
    // Circle.
    profile { 1f },
    // Rounded square (superellipse-ish), corners on the diagonals.
    profile { theta ->
        val c = abs(cos(theta)).toDouble()
        val s = abs(sin(theta)).toDouble()
        ((c.pow(3.5) + s.pow(3.5)).pow(-1.0 / 3.5) / 1.16).toFloat()
    },
)

private fun profile(radius: (Float) -> Float): FloatArray =
    FloatArray(SAMPLES) { i -> radius(i * (2f * PI / SAMPLES).toFloat()) }
