package sdui_frontend.theme

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import sdui_frontend.schema.SduiSchemaDocument
import java.io.File

@Serializable
data class ColorTheme(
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

@Serializable
data class ThemeConfig(
    val name: String = "SDUI",
    val light: ColorTheme,
    val dark: ColorTheme,
    /**
     * Accessibility: scales all text (1.0 = normal). Servers can ship e.g. 1.25
     * for larger text; the client applies it through LocalDensity.
     */
    val fontScale: Float = 1f,
    /**
     * How the app presents itself, like the PWA display modes: "fullscreen"
     * hides the system bars, "standalone" (default) keeps them, "minimal-ui"
     * and "browser" are accepted for parity. Only platforms with system bars
     * act on it (Android today).
     */
    val displayMode: String = "standalone",
)

/**
 * Reads the theme at server start: `THEME_FILE` when set, otherwise the bundled
 * `theme.json`. The file is validated against `schema/sdui-theme.schema.json`
 * before decoding, so invalid files fail fast with a clear message listing the
 * offending paths.
 */
object ThemeSource {

    private val json = Json { ignoreUnknownKeys = true }

    fun load(path: String? = System.getenv("THEME_FILE")): ThemeConfig {
        val source = if (path != null) {
            File(path).also { require(it.isFile) { "Theme file $path does not exist" } }
        } else {
            null
        }
        val where = source?.let { " in ${it.path}" } ?: ""
        val text = source?.readText()
            ?: ThemeSource::class.java.classLoader.getResourceAsStream("theme.json")
                ?.bufferedReader()?.use { it.readText() }
            ?: error("No theme.json on the classpath and THEME_FILE is not set")

        val element = try {
            Json.parseToJsonElement(text)
        } catch (e: Exception) {
            error("Invalid theme$where: ${e.message}")
        }
        val errors = SduiSchemaDocument.THEME.validate(element)
        require(errors.isEmpty()) { "Invalid theme$where: ${errors.joinToString("; ")}" }

        return try {
            json.decodeFromString<ThemeConfig>(text)
        } catch (e: Exception) {
            error("Invalid theme$where: ${e.message}")
        }
    }
}
