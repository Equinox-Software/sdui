package nyx.sdui.model

import kotlinx.serialization.Serializable

/** Mirrors the server's theme.json (read by the server at start, served at GET /theme). */
@Serializable
data class ServerTheme(
    val name: String = "SDUI",
    val light: ServerColorTheme,
    val dark: ServerColorTheme,
    /** Accessibility text scaling from the server theme (1.0 = normal). */
    val fontScale: Float = 1f,
)

@Serializable
data class ServerColorTheme(
    val primary: String,
    val onPrimary: String,
    val secondary: String,
    val tertiary: String,
    val background: String,
    val onBackground: String,
    val surface: String,
    val onSurface: String,
    val error: String,
    val onError: String,
)
