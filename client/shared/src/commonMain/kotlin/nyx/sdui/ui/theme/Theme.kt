package nyx.sdui.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import nyx.sdui.model.ServerColorTheme
import nyx.sdui.model.ServerTheme

private val DarkColorScheme = darkColorScheme(
    primary = Purple80,
    secondary = PurpleGrey80,
    tertiary = Pink80,
)

private val LightColorScheme = lightColorScheme(
    primary = Purple40,
    secondary = PurpleGrey40,
    tertiary = Pink40,
)

/** Dynamic (wallpaper based) colors where the platform supports them, null otherwise. */
@Composable
expect fun platformDynamicColorScheme(darkTheme: Boolean): ColorScheme?

/**
 * The app theme. A [serverTheme] (from the server's theme file, fetched via GET /theme)
 * wins over dynamic/system colors; without one, dynamic colors where available and the
 * built-in scheme otherwise.
 */
@Composable
fun SduiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    serverTheme: ServerTheme? = null,
    content: @Composable () -> Unit,
) {
    val dynamic = if (dynamicColor && serverTheme == null) platformDynamicColorScheme(darkTheme) else null
    val colorScheme = when {
        serverTheme != null -> (if (darkTheme) serverTheme.dark else serverTheme.light).toColorScheme(darkTheme)
        dynamic != null -> dynamic
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    // Accessibility: the server theme may ask for larger text (fontScale > 1).
    val fontScale = serverTheme?.fontScale?.takeIf { it in 0.8f..2.0f && it != 1f }
    val themed: @Composable () -> Unit = {
        // Material 3 Expressive design tokens where the multiplatform
        // Material3 port exposes them publicly: the expressive shape scale
        // (see Shape.kt). The expressive motion scheme and built-in
        // loading indicator are internal in this port, so loading uses our
        // own ExpressiveLoadingIndicator instead. The app has no custom
        // animations yet - when it grows some, they should use springy
        // expressive specs (low damping ratio, medium stiffness).
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = Shape,
            typography = Typography,
            content = content,
        )
    }
    if (fontScale == null) {
        themed()
    } else {
        val density = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides
                androidx.compose.ui.unit.Density(density.density, fontScale),
        ) {
            themed()
        }
    }
}

/** Maps the server's #RRGGBB values onto a Material scheme; unparsable values fall back. */
private fun ServerColorTheme.toColorScheme(darkTheme: Boolean): ColorScheme {
    fun color(value: String, fallback: Color): Color =
        value.removePrefix("#").toIntOrNull(16)?.let { Color(0xFF000000L or it.toLong()) } ?: fallback

    return if (darkTheme) {
        darkColorScheme(
            primary = color(primary, Purple80),
            onPrimary = color(onPrimary, Color(0xFF381E72)),
            secondary = color(secondary, PurpleGrey80),
            tertiary = color(tertiary, Pink80),
            background = color(background, Color(0xFF1C1B1F)),
            onBackground = color(onBackground, Color(0xFFE6E1E5)),
            surface = color(surface, Color(0xFF1C1B1F)),
            onSurface = color(onSurface, Color(0xFFE6E1E5)),
            error = color(error, Color(0xFFF2B8B5)),
            onError = color(onError, Color(0xFF601410)),
        )
    } else {
        lightColorScheme(
            primary = color(primary, Purple40),
            onPrimary = color(onPrimary, Color.White),
            secondary = color(secondary, PurpleGrey40),
            tertiary = color(tertiary, Pink40),
            background = color(background, Color(0xFFFFFBFE)),
            onBackground = color(onBackground, Color(0xFF1C1B1F)),
            surface = color(surface, Color(0xFFFFFBFE)),
            onSurface = color(onSurface, Color(0xFF1C1B1F)),
            error = color(error, Color(0xFFB3261E)),
            onError = color(onError, Color.White),
        )
    }
}
