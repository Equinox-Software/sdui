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
    /** PWA-style presentation mode ("fullscreen", "standalone", "minimal-ui", "browser"). */
    val displayMode: String? = null,
)

/** PWA-style display modes the server theme can request. */
enum class DisplayMode {
    FULLSCREEN,
    STANDALONE,
    MINIMAL_UI,
    BROWSER,
    ;

    /** Only fullscreen hides the system bars. */
    val hidesSystemBars: Boolean get() = this == FULLSCREEN

    companion object {
        fun from(value: String?): DisplayMode = when (value?.trim()?.lowercase()?.replace('_', '-')) {
            "fullscreen" -> FULLSCREEN
            "minimal-ui" -> MINIMAL_UI
            "browser" -> BROWSER
            else -> STANDALONE
        }
    }
}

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
