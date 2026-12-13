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

    private companion object {
        const val KEY_USERNAME = "userLogin_MAIL"
        const val KEY_PASSWORD = "userLogin_PASSWORD"
        const val KEY_TOKEN = "userLogin_TOKEN"
    }
}

/** Web server settings store backed by localStorage. */
class LocalStorageServerSettingsStore : ServerSettingsStore {

    override var current: ServerSettings = read()
        private set

    override fun connect(url: String, autoConnect: Boolean): ServerSettings {
        val updated = ServerSettings(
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

    private fun read(): ServerSettings = ServerSettings(
        serverUrl = localStorage.getItem(KEY_SERVER_URL)?.takeIf { it.isNotBlank() },
        autoConnect = localStorage.getItem(KEY_AUTO_CONNECT)?.toBooleanStrictOrNull() ?: false,
        history = localStorage.getItem(KEY_HISTORY)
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
