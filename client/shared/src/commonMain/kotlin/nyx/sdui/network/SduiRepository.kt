package nyx.sdui.network

import kotlinx.serialization.json.JsonElement
import nyx.sdui.components.base.Component
import nyx.sdui.model.BackendError
import nyx.sdui.model.RouteTokenResponse
import nyx.sdui.model.ServerTheme
import nyx.sdui.model.UserLogin

sealed interface AuthResult {
    data class Success(val response: RouteTokenResponse) : AuthResult
    data class Rejected(val error: BackendError) : AuthResult
    /** [cause] is any throwable: on the web, failed fetches surface as JS errors that are no [Exception]. */
    data class Failure(val cause: Throwable) : AuthResult
}

interface SduiRepository {
    fun getUserLogin(): UserLogin?
    fun saveToken(token: String)

    /** Persists the server-issued token expiry (epoch millis). */
    fun saveTokenValidity(validUntil: Long) {}

    /** Stored token expiry, or null when unknown (older sessions). */
    fun tokenExpiry(): Long? = null

    /** Drops token + expiry but keeps the saved credentials for sign-in. */
    fun clearToken() {}
    suspend fun logIn(user: UserLogin): AuthResult
    suspend fun signUp(user: UserLogin): AuthResult

    /**
     * Current window size class ("compact"/"medium"/"expanded", see
     * [nyx.sdui.ui.ViewportBucket]), sent as X-SDUI-Viewport on content
     * requests so the server can adapt page structure to the screen.
     * Null = unknown size; servers then fall back to the compact layout.
     */
    fun setViewport(bucket: String?) {}
    suspend fun getContent(route: String, data: Map<String, JsonElement> = emptyMap()): Component
    suspend fun performClick(id: String, data: Map<String, JsonElement> = emptyMap()): Component

    /**
     * The UI theme the server was started with (GET /theme), or null when the server
     * has none or cannot be reached. Cosmetic only - failures must not block the app.
     */
    suspend fun getTheme(): ServerTheme?

    /** Fetches [route] and returns the file the server responds with. */
    suspend fun download(route: String, data: Map<String, JsonElement> = emptyMap()): DownloadedFile

    /** Server-sent events from [path], used for live pages. */
    fun events(path: String): kotlinx.coroutines.flow.Flow<String>

    /** Forgets the signed-in user (credentials and token). */
    fun logout()
}
