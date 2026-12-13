package sdui_frontend.theme

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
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
)

/**
 * Reads the theme at server start: `THEME_FILE` when set, otherwise the bundled
 * `theme.json`. Invalid files fail fast with a clear message.
 */
object ThemeSource {

    private val json = Json { ignoreUnknownKeys = true }
    private val hexColor = Regex("^#[0-9A-Fa-f]{6}$")

    fun load(path: String? = System.getenv("THEME_FILE")): ThemeConfig {
        val source = if (path != null) {
            File(path).also { require(it.isFile) { "Theme file $path does not exist" } }
        } else {
            null
        }
        val text = source?.readText()
            ?: ThemeSource::class.java.classLoader.getResourceAsStream("theme.json")
                ?.bufferedReader()?.use { it.readText() }
            ?: error("No theme.json on the classpath and THEME_FILE is not set")

        val theme = try {
            json.decodeFromString<ThemeConfig>(text)
        } catch (e: Exception) {
            error("Invalid theme${source?.let { " in ${it.path}" } ?: ""}: ${e.message}")
        }
        theme.validate()
        return theme
    }

    private fun ThemeConfig.validate() {
        listOf(light to "light", dark to "dark").forEach { (colors, name) ->
            listOf(
                colors.primary, colors.onPrimary, colors.secondary, colors.tertiary,
                colors.background, colors.onBackground, colors.surface, colors.onSurface,
                colors.error, colors.onError,
            ).forEach { color ->
                require(hexColor.matches(color)) { "Invalid color '$color' in $name theme (expected #RRGGBB)" }
            }
        }
    }
}
