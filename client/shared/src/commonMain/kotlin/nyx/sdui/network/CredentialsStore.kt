package nyx.sdui.network

import nyx.sdui.model.UserLogin

/** Persists the user credentials and token. Implementations are platform specific. */
interface CredentialsStore {
    fun load(): UserLogin?
    fun save(user: UserLogin)
    fun saveToken(token: String)
    fun token(): String?
    fun clear()

    /** Server-issued token expiry (epoch millis), so an expired session can be
     * dropped locally instead of failing on the first request. */
    fun saveTokenExpiry(validUntil: Long) {}
    fun tokenExpiry(): Long? = null

    /** Forget only the token (and expiry); the saved username/password stay for sign-in. */
    fun clearToken() {}
}
