package nyx.sdui.network

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.http.contentType
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import kotlinx.serialization.json.JsonElement
import nyx.sdui.components.base.Component
import nyx.sdui.model.BackendError
import nyx.sdui.model.RouteTokenResponse
import nyx.sdui.model.UserLogin

class HttpSduiRepository(
    private val client: HttpClient,
    private val credentials: CredentialsStore,
    private val serverSettings: ServerSettingsStore,
) : SduiRepository {

    private val baseUrl: String
        get() = (serverSettings.current.serverUrl ?: DEFAULT_SERVER_URL).trimEnd('/')

    override fun getUserLogin(): UserLogin? = credentials.load()

    override fun saveToken(token: String) = credentials.saveToken(token)

    override suspend fun logIn(user: UserLogin): AuthResult = requestAuth(user)

    override suspend fun signUp(user: UserLogin): AuthResult {
        credentials.save(user)
        return requestAuth(user)
    }

    private suspend fun requestAuth(user: UserLogin): AuthResult = try {
        val response = client.post("$baseUrl/auth/login") { setBody(user) }
        runCatching { AuthResult.Success(response.body<RouteTokenResponse>()) }
            .getOrElse { AuthResult.Rejected(response.body<BackendError>()) }
    } catch (e: Exception) {
        AuthResult.Failure(e)
    }

    override suspend fun getContent(route: String, data: Map<String, Any>): Component =
        client.get("$baseUrl/content/$route") {
            applySduiHeaders()
            setBody(data.toJsonBody())
        }.body()

    override suspend fun performClick(id: String, data: Map<String, Any>): Component =
        client.post("$baseUrl/click$id") {
            applySduiHeaders()
            setBody(data.toJsonBody())
        }.body()

    override suspend fun download(route: String, data: Map<String, Any>): DownloadedFile {
        val response = client.post("$baseUrl/${route.trimStart('/')}") {
            applySduiHeaders()
            setBody(data.toJsonBody())
        }
        return DownloadedFile(
            fileName = response.headers[io.ktor.http.HttpHeaders.ContentDisposition]
                ?.substringAfter("filename=\"", "")
                ?.substringBefore('"')
                ?.takeIf { it.isNotBlank() }
                ?: "download.bin",
            mimeType = response.contentType()?.toString() ?: "application/octet-stream",
            bytes = response.body(),
        )
    }

    override fun logout() = credentials.clear()

    /** Sends the token (for role-based content) and the selected language. */
    private fun io.ktor.client.request.HttpRequestBuilder.applySduiHeaders() {
        credentials.token()?.let { header(io.ktor.http.HttpHeaders.Authorization, "Bearer $it") }
        serverSettings.current.language?.let { header(io.ktor.http.HttpHeaders.AcceptLanguage, it) }
    }

    private fun Map<String, Any>.toJsonBody(): Map<String, JsonElement> =
        mapNotNull { (key, value) -> serializeAny(value)?.let { key to it } }.toMap()
}
