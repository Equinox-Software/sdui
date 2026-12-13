package nyx.sdui.network

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import io.ktor.http.Url
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Where the app connects to, and what it should do on the next start. */
data class ServerSettings(
    val serverUrl: String? = null,
    val autoConnect: Boolean = false,
    val history: List<String> = emptyList(),
)

interface ServerSettingsStore {
    val current: ServerSettings

    /**
     * Records [url] as the current server (normalized), puts it at the top of the history
     * and persists everything including [autoConnect].
     */
    fun connect(url: String, autoConnect: Boolean): ServerSettings
}

/**
 * Normalizes user input into a server URL: trims, drops trailing slashes and adds a scheme
 * (http for local/private hosts, https otherwise). Returns null for invalid input.
 */
fun normalizeServerUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null

    val withoutScheme = trimmed.substringAfter("://")
    val host = withoutScheme.substringBefore('/').substringBefore(':')
    if (host.isBlank()) return null

    val scheme = if ("://" in trimmed) {
        trimmed.substringBefore("://")
    } else if (host == "localhost" || host == "10.0.2.2" || IPV4.matches(host)) {
        "http"
    } else {
        "https"
    }

    val normalized = "$scheme://$withoutScheme".trimEnd('/')
    return runCatching { Url(normalized) }.map { normalized }.getOrNull()
}

private val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")

/** Simple non-persistent store, used as the default and in tests. */
class InMemoryServerSettingsStore(initial: ServerSettings = ServerSettings()) : ServerSettingsStore {
    override var current: ServerSettings = initial
        private set

    override fun connect(url: String, autoConnect: Boolean): ServerSettings {
        current = ServerSettings(
            serverUrl = url,
            autoConnect = autoConnect,
            history = (listOf(url) + current.history).distinct(),
        )
        return current
    }
}

class EncryptedServerSettingsStore(context: Context) : ServerSettingsStore {

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        context,
        "server-prefs",
        MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    override var current: ServerSettings = readFromPrefs()
        private set

    override fun connect(url: String, autoConnect: Boolean): ServerSettings {
        val history = (listOf(url) + current.history).distinct().take(MAX_HISTORY)
        val updated = ServerSettings(serverUrl = url, autoConnect = autoConnect, history = history)
        prefs.edit {
            putString(KEY_SERVER_URL, updated.serverUrl)
            putBoolean(KEY_AUTO_CONNECT, updated.autoConnect)
            putString(KEY_HISTORY, Json.encodeToString(ListSerializer(String.serializer()), updated.history))
        }
        current = updated
        return updated
    }

    private fun readFromPrefs(): ServerSettings = ServerSettings(
        serverUrl = prefs.getString(KEY_SERVER_URL, null),
        autoConnect = prefs.getBoolean(KEY_AUTO_CONNECT, false),
        history = prefs.getString(KEY_HISTORY, null)
            ?.let { runCatching { Json.decodeFromString(ListSerializer(String.serializer()), it) }.getOrNull() }
            .orEmpty(),
    )

    private companion object {
        const val KEY_SERVER_URL = "server_url"
        const val KEY_AUTO_CONNECT = "auto_connect"
        const val KEY_HISTORY = "server_history"
        const val MAX_HISTORY = 10
    }
}
