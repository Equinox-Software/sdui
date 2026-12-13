package nyx.sdui.network

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import nyx.sdui.model.UserLogin
import java.util.prefs.Preferences

private fun sduiPreferences() = Preferences.userRoot().node("nyx/sdui")

/** Desktop credentials store backed by [Preferences]. */
class PreferencesCredentialsStore(
    private val prefs: Preferences = sduiPreferences(),
) : CredentialsStore {

    override fun load(): UserLogin? {
        val username = prefs.get(KEY_USERNAME, null) ?: return null
        val password = prefs.get(KEY_PASSWORD, null) ?: return null
        return UserLogin(username, password)
    }

    override fun save(user: UserLogin) {
        prefs.put(KEY_USERNAME, user.username)
        prefs.put(KEY_PASSWORD, user.password)
        prefs.flush()
    }

    override fun saveToken(token: String) {
        prefs.put(KEY_TOKEN, token)
        prefs.flush()
    }

    override fun token(): String? = prefs.get(KEY_TOKEN, null)

    override fun saveTokenExpiry(validUntil: Long) {
        prefs.putLong(KEY_TOKEN_EXPIRY, validUntil)
        prefs.flush()
    }

    override fun tokenExpiry(): Long? =
        if (prefs.getLong(KEY_TOKEN_EXPIRY, -1L) >= 0L) prefs.getLong(KEY_TOKEN_EXPIRY, -1L) else null

    override fun clearToken() {
        prefs.remove(KEY_TOKEN)
        prefs.remove(KEY_TOKEN_EXPIRY)
        prefs.flush()
    }

    override fun clear() {
        listOf(KEY_USERNAME, KEY_PASSWORD, KEY_TOKEN, KEY_TOKEN_EXPIRY).forEach(prefs::remove)
        prefs.flush()
    }

    private companion object {
        const val KEY_USERNAME = "userLogin_MAIL"
        const val KEY_PASSWORD = "userLogin_PASSWORD"
        const val KEY_TOKEN = "userLogin_TOKEN"
        const val KEY_TOKEN_EXPIRY = "userLogin_TOKEN_EXPIRY"
    }
}

/** Desktop server settings store backed by [Preferences]. */
class PreferencesServerSettingsStore(
    private val prefs: Preferences = sduiPreferences(),
) : ServerSettingsStore {

    override var current: ServerSettings = read()
        private set

    override fun connect(url: String, autoConnect: Boolean): ServerSettings {
        val updated = current.copy(
            serverUrl = url,
            autoConnect = autoConnect,
            history = (listOf(url) + current.history).distinct().take(MAX_HISTORY),
        )
        prefs.put(KEY_SERVER_URL, updated.serverUrl)
        prefs.putBoolean(KEY_AUTO_CONNECT, updated.autoConnect)
        prefs.put(KEY_HISTORY, Json.encodeToString(ListSerializer(String.serializer()), updated.history))
        prefs.flush()
        current = updated
        return updated
    }

    override fun setLanguage(languageTag: String?): ServerSettings {
        prefs.put(KEY_LANGUAGE, languageTag)
        prefs.flush()
        current = current.copy(language = languageTag)
        return current
    }

    override fun setDarkMode(darkMode: String?): ServerSettings {
        if (darkMode == null) prefs.remove(KEY_DARK_MODE) else prefs.put(KEY_DARK_MODE, darkMode)
        prefs.flush()
        current = current.copy(darkMode = darkMode)
        return current
    }

    private fun read(): ServerSettings = ServerSettings(
        serverUrl = prefs.get(KEY_SERVER_URL, null),
        autoConnect = prefs.getBoolean(KEY_AUTO_CONNECT, false),
        history = prefs.get(KEY_HISTORY, null)
            ?.let { runCatching { Json.decodeFromString(ListSerializer(String.serializer()), it) }.getOrNull() }
            .orEmpty(),
        language = prefs.get(KEY_LANGUAGE, null),
        darkMode = prefs.get(KEY_DARK_MODE, null),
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
