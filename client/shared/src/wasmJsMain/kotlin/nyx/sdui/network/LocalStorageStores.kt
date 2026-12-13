package nyx.sdui.network

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import nyx.sdui.model.UserLogin
import kotlinx.browser.localStorage

/** Web credentials store backed by localStorage. */
class LocalStorageCredentialsStore : CredentialsStore {

    override fun load(): UserLogin? {
        val username = localStorage.getItem(KEY_USERNAME) ?: return null
        val password = localStorage.getItem(KEY_PASSWORD) ?: return null
        return UserLogin(username, password)
    }

    override fun save(user: UserLogin) {
        localStorage.setItem(KEY_USERNAME, user.username)
        localStorage.setItem(KEY_PASSWORD, user.password)
    }

    override fun saveToken(token: String) {
        localStorage.setItem(KEY_TOKEN, token)
    }

    override fun token(): String? = localStorage.getItem(KEY_TOKEN)

    override fun saveTokenExpiry(validUntil: Long) {
        localStorage.setItem(KEY_TOKEN_EXPIRY, validUntil.toString())
    }

    override fun tokenExpiry(): Long? =
        localStorage.getItem(KEY_TOKEN_EXPIRY)?.toLongOrNull()

    override fun clearToken() {
        localStorage.removeItem(KEY_TOKEN)
        localStorage.removeItem(KEY_TOKEN_EXPIRY)
    }

    override fun clear() {
        listOf(KEY_USERNAME, KEY_PASSWORD, KEY_TOKEN, KEY_TOKEN_EXPIRY).forEach(localStorage::removeItem)
    }

    private companion object {
        const val KEY_USERNAME = "userLogin_MAIL"
        const val KEY_PASSWORD = "userLogin_PASSWORD"
        const val KEY_TOKEN = "userLogin_TOKEN"
        const val KEY_TOKEN_EXPIRY = "userLogin_TOKEN_EXPIRY"
    }
}

/** Web server settings store backed by localStorage. */
class LocalStorageServerSettingsStore : ServerSettingsStore {

    override var current: ServerSettings = read()
        private set

    override fun connect(url: String, autoConnect: Boolean): ServerSettings {
        val updated = current.copy(
            serverUrl = url,
            autoConnect = autoConnect,
            history = (listOf(url) + current.history).distinct().take(MAX_HISTORY),
        )
        localStorage.setItem(KEY_SERVER_URL, updated.serverUrl ?: "")
        localStorage.setItem(KEY_AUTO_CONNECT, updated.autoConnect.toString())
        localStorage.setItem(KEY_HISTORY, Json.encodeToString(ListSerializer(String.serializer()), updated.history))
        current = updated
        return updated
    }

    override fun setLanguage(languageTag: String?): ServerSettings {
        if (languageTag == null) localStorage.removeItem(KEY_LANGUAGE) else localStorage.setItem(KEY_LANGUAGE, languageTag)
        current = current.copy(language = languageTag)
        return current
    }

    override fun setDarkMode(darkMode: String?): ServerSettings {
        if (darkMode == null) localStorage.removeItem(KEY_DARK_MODE) else localStorage.setItem(KEY_DARK_MODE, darkMode)
        current = current.copy(darkMode = darkMode)
        return current
    }

    private fun read(): ServerSettings = ServerSettings(
        serverUrl = localStorage.getItem(KEY_SERVER_URL)?.takeIf { it.isNotBlank() },
        autoConnect = localStorage.getItem(KEY_AUTO_CONNECT)?.toBooleanStrictOrNull() ?: false,
        history = localStorage.getItem(KEY_HISTORY)
            ?.let { runCatching { Json.decodeFromString(ListSerializer(String.serializer()), it) }.getOrNull() }
            .orEmpty(),
        language = localStorage.getItem(KEY_LANGUAGE),
        darkMode = localStorage.getItem(KEY_DARK_MODE),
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
