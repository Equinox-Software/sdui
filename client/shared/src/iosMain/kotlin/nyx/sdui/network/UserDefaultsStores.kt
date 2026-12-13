package nyx.sdui.network

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import nyx.sdui.model.UserLogin
import platform.Foundation.NSUserDefaults

/** iOS credentials store backed by [NSUserDefaults]. */
class UserDefaultsCredentialsStore(
    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) : CredentialsStore {

    override fun load(): UserLogin? {
        val username = defaults.stringForKey(KEY_USERNAME) ?: return null
        val password = defaults.stringForKey(KEY_PASSWORD) ?: return null
        return UserLogin(username, password)
    }

    override fun save(user: UserLogin) {
        defaults.setObject(user.username, forKey = KEY_USERNAME)
        defaults.setObject(user.password, forKey = KEY_PASSWORD)
    }

    override fun saveToken(token: String) {
        defaults.setObject(token, forKey = KEY_TOKEN)
    }

    override fun token(): String? = defaults.stringForKey(KEY_TOKEN)

    override fun saveTokenExpiry(validUntil: Long) {
        defaults.setObject(validUntil.toString(), forKey = KEY_TOKEN_EXPIRY)
    }

    override fun tokenExpiry(): Long? =
        defaults.stringForKey(KEY_TOKEN_EXPIRY)?.toLongOrNull()

    override fun clearToken() {
        defaults.removeObjectForKey(KEY_TOKEN)
        defaults.removeObjectForKey(KEY_TOKEN_EXPIRY)
    }

    override fun clear() {
        listOf(KEY_USERNAME, KEY_PASSWORD, KEY_TOKEN, KEY_TOKEN_EXPIRY).forEach(defaults::removeObjectForKey)
    }

    private companion object {
        const val KEY_USERNAME = "userLogin_MAIL"
        const val KEY_PASSWORD = "userLogin_PASSWORD"
        const val KEY_TOKEN = "userLogin_TOKEN"
        const val KEY_TOKEN_EXPIRY = "userLogin_TOKEN_EXPIRY"
    }
}

/** iOS server settings store backed by [NSUserDefaults]. */
class UserDefaultsServerSettingsStore(
    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults,
) : ServerSettingsStore {

    override var current: ServerSettings = read()
        private set

    override fun connect(url: String, autoConnect: Boolean): ServerSettings {
        val updated = current.copy(
            serverUrl = url,
            autoConnect = autoConnect,
            history = (listOf(url) + current.history).distinct().take(MAX_HISTORY),
        )
        defaults.setObject(updated.serverUrl, forKey = KEY_SERVER_URL)
        defaults.setBool(updated.autoConnect, forKey = KEY_AUTO_CONNECT)
        defaults.setObject(
            Json.encodeToString(ListSerializer(String.serializer()), updated.history),
            forKey = KEY_HISTORY,
        )
        current = updated
        return updated
    }

    override fun setLanguage(languageTag: String?): ServerSettings {
        defaults.setObject(languageTag, forKey = KEY_LANGUAGE)
        current = current.copy(language = languageTag)
        return current
    }

    override fun setDarkMode(darkMode: String?): ServerSettings {
        defaults.setObject(darkMode, forKey = KEY_DARK_MODE)
        current = current.copy(darkMode = darkMode)
        return current
    }

    private fun read(): ServerSettings = ServerSettings(
        serverUrl = defaults.stringForKey(KEY_SERVER_URL),
        autoConnect = defaults.boolForKey(KEY_AUTO_CONNECT),
        history = defaults.stringForKey(KEY_HISTORY)
            ?.let { runCatching { Json.decodeFromString(ListSerializer(String.serializer()), it) }.getOrNull() }
            .orEmpty(),
        language = defaults.stringForKey(KEY_LANGUAGE),
        darkMode = defaults.stringForKey(KEY_DARK_MODE),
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
