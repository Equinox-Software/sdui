package nyx.sdui.network

import nyx.sdui.model.UserLogin

/** Persists the user credentials and token. Implementations are platform specific. */
interface CredentialsStore {
    fun load(): UserLogin?
    fun save(user: UserLogin)
    fun saveToken(token: String)
    fun token(): String?
    fun clear()
}
