package nyx.sdui

import kotlinx.serialization.json.JsonPrimitive
import nyx.sdui.components.base.Component
import nyx.sdui.components.base.ComponentType
import nyx.sdui.model.BackendError
import nyx.sdui.model.RouteTokenResponse
import nyx.sdui.model.ServerTheme
import nyx.sdui.model.UserLogin
import nyx.sdui.network.AuthResult
import nyx.sdui.network.CredentialsStore
import nyx.sdui.network.DownloadedFile
import nyx.sdui.network.FileSaver
import nyx.sdui.network.SduiRepository

fun textComponent(id: String, text: String = "text") = Component(
    id = id,
    type = ComponentType.TEXT,
    data = JsonPrimitive(text),
)

class FakeCredentialsStore : CredentialsStore {
    var user: UserLogin? = null
    var token: String? = null

    override fun load(): UserLogin? = user
    override fun save(user: UserLogin) {
        this.user = user
    }

    override fun saveToken(token: String) {
        this.token = token
    }

    override fun token(): String? = token

    override fun clear() {
        user = null
        token = null
    }
}

class FakeSduiRepository : SduiRepository {
    var theme: ServerTheme? = null
    var themeRequests = 0
    var contentDelayMs: Long = 0
    var savedLogin: UserLogin? = null
    var savedToken: String? = null
    var authResult: AuthResult = AuthResult.Success(RouteTokenResponse("token", 1_000, listOf("a", "b")))
    /** Thrown from logIn/signUp instead of returning [authResult] - e.g. a JS error on the web. */
    var authThrowable: Throwable? = null
    var contentResults = mutableMapOf<String, Result<Component>>()
    val contentRequests = mutableListOf<Pair<String, Map<String, kotlinx.serialization.json.JsonElement>>>()

    override fun getUserLogin(): UserLogin? = savedLogin

    override fun saveToken(token: String) {
        savedToken = token
    }

    override suspend fun logIn(user: UserLogin): AuthResult {
        authThrowable?.let { throw it }
        return authResult
    }

    override suspend fun signUp(user: UserLogin): AuthResult {
        authThrowable?.let { throw it }
        return authResult
    }

    override suspend fun getTheme(): ServerTheme? {
        themeRequests++
        return theme
    }

    override suspend fun getContent(route: String, data: Map<String, kotlinx.serialization.json.JsonElement>): Component {
        contentRequests += route to data
        if (contentDelayMs > 0) kotlinx.coroutines.delay(contentDelayMs)
        return contentResults[route]?.getOrThrow() ?: textComponent(route)
    }

    override suspend fun performClick(id: String, data: Map<String, kotlinx.serialization.json.JsonElement>): Component =
        textComponent(id)

    val downloadRequests = mutableListOf<Pair<String, Map<String, kotlinx.serialization.json.JsonElement>>>()
    var downloadResult: Result<DownloadedFile> = Result.success(
        DownloadedFile("contract.pdf", "application/pdf", byteArrayOf(1, 2, 3)),
    )

    val eventFlow = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 8)
    var eventsCalls = 0

    /** Makes the first events() subscription fail like a dropped stream. */
    var failEventsOnce = false

    override fun events(path: String): kotlinx.coroutines.flow.Flow<String> {
        eventsCalls++
        return if (failEventsOnce && eventsCalls == 1) {
            kotlinx.coroutines.flow.flow { throw java.io.IOException("stream dropped") }
        } else {
            eventFlow
        }
    }

    override suspend fun download(route: String, data: Map<String, kotlinx.serialization.json.JsonElement>): DownloadedFile {
        downloadRequests += route to data
        return downloadResult.getOrThrow()
    }

    override fun logout() {
        savedLogin = null
        savedToken = null
    }
}

class FakeFileSaver : FileSaver {
    val saved = mutableListOf<Triple<String, String, ByteArray>>()

    override suspend fun save(fileName: String, mimeType: String, bytes: ByteArray): String {
        saved += Triple(fileName, mimeType, bytes)
        return "Saved $fileName"
    }
}

fun rejected(errorCode: Int) = AuthResult.Rejected(BackendError(errorCode, "backend says no"))
