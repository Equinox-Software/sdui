package nyx.sdui.network

import io.ktor.http.Url

/** Fallback when no server has been selected yet. */
const val DEFAULT_SERVER_URL = "https://sdui-zeta.vercel.app"

/** Where the app connects to, and what it should do on the next start. */
data class ServerSettings(
    val serverUrl: String? = null,
    val autoConnect: Boolean = false,
    val history: List<String> = emptyList(),
    /** BCP-47 tag sent as Accept-Language, null = platform default. */
    val language: String? = null,
    /** Appearance: "dark", "light", or null = follow the system. */
    val darkMode: String? = null,
)

interface ServerSettingsStore {
    val current: ServerSettings

    /**
     * Records [url] as the current server (normalized), puts it at the top of the history
     * and persists everything including [autoConnect].
     */
    fun connect(url: String, autoConnect: Boolean): ServerSettings

    /** Persists the display language used for server content. */
    fun setLanguage(languageTag: String?): ServerSettings

    /** Persists the appearance: "dark", "light", or null = follow the system. */
    fun setDarkMode(darkMode: String?): ServerSettings
}

/**
 * Normalizes user input into a server URL: trims, drops trailing slashes and adds a scheme
 * (http only for local/private hosts, https otherwise). Cleartext http to a public host is
 * rejected - the password and token must never travel in the clear. Returns null for invalid input.
 */
fun normalizeServerUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null

    val withoutScheme = trimmed.substringAfter("://")
    val host = withoutScheme.substringBefore('/').substringBefore(':')
    if (host.isBlank()) return null

    val scheme = if ("://" in trimmed) {
        trimmed.substringBefore("://").lowercase()
    } else if (isLocalHost(host)) {
        "http"
    } else {
        "https"
    }
    if (scheme !in setOf("http", "https")) return null
    if (scheme == "http" && !isLocalHost(host)) return null

    val normalized = "$scheme://$withoutScheme".trimEnd('/')
    return runCatching { Url(normalized) }.map { normalized }.getOrNull()
}

private val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")

/** Loopback, emulator host and private LAN ranges - the only places plain http is allowed. */
internal fun isLocalHost(host: String): Boolean {
    val h = host.lowercase()
    if (h == "localhost" || h == "10.0.2.2" || h.endsWith(".local")) return true
    if (!IPV4.matches(h)) return false
    return h.startsWith("127.") ||
        h.startsWith("10.") ||
        h.startsWith("192.168.") ||
        Regex("""^172\.(1[6-9]|2\d|3[01])\.""").containsMatchIn(h)
}

/** Simple non-persistent store, used as the default and in tests. */
class InMemoryServerSettingsStore(initial: ServerSettings = ServerSettings()) : ServerSettingsStore {
    override var current: ServerSettings = initial
        private set

    override fun connect(url: String, autoConnect: Boolean): ServerSettings {
        current = current.copy(
            serverUrl = url,
            autoConnect = autoConnect,
            history = (listOf(url) + current.history).distinct(),
        )
        return current
    }

    override fun setLanguage(languageTag: String?): ServerSettings {
        current = current.copy(language = languageTag)
        return current
    }

    override fun setDarkMode(darkMode: String?): ServerSettings {
        current = current.copy(darkMode = darkMode)
        return current
    }
}
