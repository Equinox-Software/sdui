package nyx.sdui.network

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/** Android implementation backed by [EncryptedSharedPreferences]. */
class EncryptedServerSettingsStore(context: Context) : ServerSettingsStore {

    // The security-crypto library is deprecated without a replacement, and its
    // Keystore-backed storage is still the platform's safest option for secrets.
    @Suppress("DEPRECATION")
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
        val updated = current.copy(serverUrl = url, autoConnect = autoConnect, history = history)
        persist(updated)
        current = updated
        return updated
    }

    override fun setLanguage(languageTag: String?): ServerSettings {
        val updated = current.copy(language = languageTag)
        prefs.edit { putString(KEY_LANGUAGE, updated.language) }
        current = updated
        return updated
    }

    override fun setDarkMode(darkMode: String?): ServerSettings {
        val updated = current.copy(darkMode = darkMode)
        prefs.edit { if (darkMode == null) remove(KEY_DARK_MODE) else putString(KEY_DARK_MODE, darkMode) }
        current = updated
        return updated
    }

    private fun persist(settings: ServerSettings) {
        prefs.edit {
            putString(KEY_SERVER_URL, settings.serverUrl)
            putBoolean(KEY_AUTO_CONNECT, settings.autoConnect)
            putString(KEY_HISTORY, Json.encodeToString(ListSerializer(String.serializer()), settings.history))
        }
    }

    private fun readFromPrefs(): ServerSettings = ServerSettings(
        serverUrl = prefs.getString(KEY_SERVER_URL, null),
        autoConnect = prefs.getBoolean(KEY_AUTO_CONNECT, false),
        history = prefs.getString(KEY_HISTORY, null)
            ?.let { runCatching { Json.decodeFromString(ListSerializer(String.serializer()), it) }.getOrNull() }
            .orEmpty(),
        language = prefs.getString(KEY_LANGUAGE, null),
        darkMode = prefs.getString(KEY_DARK_MODE, null),
    )

    private companion object {
        const val KEY_SERVER_URL = "server_url"
        const val KEY_AUTO_CONNECT = "auto_connect"
        const val KEY_HISTORY = "server_history"
        const val KEY_LANGUAGE = "language"
        const val KEY_DARK_MODE = "dark_mode"
        const val MAX_HISTORY = 10
    }
}
