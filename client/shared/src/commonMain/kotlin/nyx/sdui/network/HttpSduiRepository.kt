package nyx.sdui.network

import io.ktor.client.HttpClient
import io.ktor.client.plugins.sse.sse
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.call.body
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.url
import io.ktor.client.request.setBody
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import nyx.sdui.SduiVersion
import nyx.sdui.VersionMismatchException
import nyx.sdui.VersionMismatchPayload
import nyx.sdui.components.base.Component
import nyx.sdui.model.BackendError
import nyx.sdui.model.RouteTokenResponse
import nyx.sdui.model.ServerTheme
import nyx.sdui.model.UserLogin
import nyx.sdui.schema.SduiSchemaValidator
import nyx.sdui.logging.AppLog
import kotlinx.coroutines.CancellationException

class HttpSduiRepository(
    private val client: HttpClient,
    private val credentials: CredentialsStore,
    private val serverSettings: ServerSettingsStore,
) : SduiRepository {

    private val baseUrl: String
        get() = (serverSettings.current.serverUrl ?: DEFAULT_SERVER_URL).trimEnd('/')

    /** Size class currently shown; read on every request (see [setViewport]). */
    private val viewportBucket = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)

    override fun setViewport(bucket: String?) {
        viewportBucket.value = bucket?.takeIf { it.isNotBlank() }
    }

    override fun getUserLogin(): UserLogin? = credentials.load()

    override fun saveToken(token: String) = credentials.saveToken(token)

    override fun saveTokenValidity(validUntil: Long) = credentials.saveTokenExpiry(validUntil)

    override fun tokenExpiry(): Long? = credentials.tokenExpiry()

    override fun clearToken() = credentials.clearToken()

    override suspend fun logIn(user: UserLogin): AuthResult = requestAuth(user)

    override suspend fun signUp(user: UserLogin): AuthResult {
        credentials.save(user)
        return requestAuth(user)
    }

    private suspend fun requestAuth(user: UserLogin): AuthResult = try {
        val response = client.post("$baseUrl/auth/login") { setBody(user) }
        // A version rejection is a failure, not a credential problem.
        if (response.status == HttpStatusCode.UpgradeRequired) response.ensureOk()
        runCatching { AuthResult.Success(response.body<RouteTokenResponse>()) }
            .getOrElse {
                val requestId = response.headers[HttpHeaders.XRequestId]
                AuthResult.Rejected(
                    runCatching { response.body<BackendError>() }.getOrNull()
                        ?.copy(requestId = requestId)
                        ?: BackendError(
                            response.status.value,
                            "We couldn't sign you in just now. Please try again.",
                            requestId,
                        ),
                )
            }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        // Throwable, not Exception: on the web a failed fetch is a JS error.
        AppLog.log("Login request failed: ${e.message}")
        AuthResult.Failure(e)
    }

    // Content loads are POSTs (with a body) because browsers forbid bodies on GET.
    // Servers older than API 3 do not accept this - the app and server API versions
    // must match; the server rejects older apps with a 426 naming both versions.
    override suspend fun getContent(route: String, data: Map<String, JsonElement>): Component {
        val response = client.post("$baseUrl/content/$route") {
            applySduiHeaders()
            setBody(data)
        }
        response.ensureOk()
        return response.decodeSduiPage()
    }

    override suspend fun performClick(id: String, data: Map<String, JsonElement>): Component {
        val response = client.post("$baseUrl/click$id") {
            applySduiHeaders()
            setBody(data)
        }
        response.ensureOk()
        return response.decodeSduiPage()
    }

    /**
     * Validates the raw page JSON against schema/sdui-page.schema.json before
     * decoding it. A contract violation is logged with the schema errors and
     * shown as a calm request error instead of rendering a broken screen.
     */
    private suspend fun HttpResponse.decodeSduiPage(): Component {
        val text = bodyAsText()
        // Parse once and reuse the element for both schema validation and decoding.
        val element = runCatching { sduiJson.parseToJsonElement(text) }.getOrElse { error ->
            AppLog.log("Server page is not valid JSON: ${error.message}")
            throw invalidPage()
        }
        val errors = SduiSchemaValidator.validatePage(element)
        if (errors.isNotEmpty()) {
            AppLog.log("Server page violates the SDUI JSON Schema: ${errors.joinToString("; ")}")
            throw invalidPage()
        }
        return runCatching { sduiJson.decodeFromJsonElement(Component.serializer(), element) }.getOrElse { error ->
            AppLog.log("Could not decode the SDUI page: ${error.message}")
            throw invalidPage()
        }
    }

    private fun HttpResponse.invalidPage() = SduiRequestException(
        message = "The server sent a page this app cannot display. Please make sure the app and server versions match.",
        requestId = headers[HttpHeaders.XRequestId],
    )

    override suspend fun download(route: String, data: Map<String, JsonElement>): DownloadedFile {
        val response = client.post("$baseUrl/${route.trimStart('/')}") {
            applySduiHeaders()
            setBody(data)
        }
        response.ensureOk()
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

    override fun events(path: String): kotlinx.coroutines.flow.Flow<String> = kotlinx.coroutines.flow.flow {
        client.sse(
            request = {
                url("$baseUrl/${path.trimStart('/')}")
                // The live streams are authenticated like every other call.
                credentials.token()?.let { header(HttpHeaders.Authorization, "Bearer $it") }
            },
        ) {
            incoming.collect { event ->
                event.data?.let { emit(it) }
            }
        }
    }

    /** Sends the token (for role-based content), the language, the app API version and the window size class. */
    private fun io.ktor.client.request.HttpRequestBuilder.applySduiHeaders() {
        credentials.token()?.let { header(io.ktor.http.HttpHeaders.Authorization, "Bearer $it") }
        serverSettings.current.language?.let { header(io.ktor.http.HttpHeaders.AcceptLanguage, it) }
        header(SduiVersion.CLIENT_VERSION_HEADER, SduiVersion.CLIENT_API.toString())
        viewportBucket.value?.let { header(SduiVersion.VIEWPORT_HEADER, it) }
    }

    override suspend fun getTheme(): ServerTheme? = try {
        val response = client.get("$baseUrl/theme") { applySduiHeaders() }
        if (!response.status.isSuccess()) {
            AppLog.log("Server returned no theme (HTTP ${response.status.value})")
            null
        } else {
            val text = response.bodyAsText()
            val element = runCatching { sduiJson.parseToJsonElement(text) }.getOrNull()
            val errors = element?.let(SduiSchemaValidator::validateTheme) ?: listOf("not valid JSON")
            if (element == null || errors.isNotEmpty()) {
                AppLog.log("Server theme violates the SDUI JSON Schema: ${errors.joinToString("; ")}")
                null
            } else {
                runCatching { sduiJson.decodeFromJsonElement(ServerTheme.serializer(), element) }
                    .onFailure { AppLog.log("Could not parse the server theme: ${it.message}") }
                    .getOrNull()
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.log("Could not fetch the server theme: ${e.message}")
        null
    }

    /**
     * Turns error responses into user-facing exceptions:
     * - 426 -> [VersionMismatchException] naming both API versions
     * - anything else -> [SduiRequestException] carrying the server's request id,
     *   so the UI can show it and support can find the matching log line.
     */
    private suspend fun HttpResponse.ensureOk() {
        if (status.isSuccess()) return
        val requestId = headers[HttpHeaders.XRequestId]
        if (status == HttpStatusCode.UpgradeRequired) {
            val payload = runCatching { body<VersionMismatchPayload>() }.getOrNull()
            throw VersionMismatchException(
                serverApi = payload?.serverApi ?: -1,
                clientApi = payload?.clientApi ?: SduiVersion.CLIENT_API,
                message = payload?.message
                    ?: "This app version doesn't match the server. Please update the app to continue.",
                requestId = requestId ?: payload?.requestId,
            )
        }
        val backendError = runCatching { body<BackendError>() }.getOrNull()
        AppLog.log("Request failed: HTTP ${status.value} [requestId=${requestId ?: backendError?.requestId}]")
        // No usable server message: fall back to plain wording (the UI maps
        // status codes to friendly text again and logs the raw details).
        val fallback = when {
            status.value == 401 -> "Your sign-in has expired. Please sign in again."
            status.value == 403 ->
                "You don't have access to this. If you think that's wrong, please contact your administrator."

            status.value == 404 ->
                "We couldn't find that on the server. It may have moved or been removed."

            status.value in 500..599 ->
                "The server had a problem just now. Please try again in a moment."

            else -> "Something didn't work as expected. Please try again."
        }
        throw SduiRequestException(
            message = backendError?.message ?: fallback,
            requestId = requestId ?: backendError?.requestId,
            statusCode = status.value,
        )
    }
}
