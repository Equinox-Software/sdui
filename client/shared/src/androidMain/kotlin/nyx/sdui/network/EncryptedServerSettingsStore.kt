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
