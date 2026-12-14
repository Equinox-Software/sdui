package sdui_frontend

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import sdui_frontend.config.ServerDependencies
import sdui_frontend.network.createBackendClient
import sdui_frontend.security.AuthConfig
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey

const val TEST_KEY_ID = "test-key"
const val TEST_ISSUER = "https://test.local"
const val TEST_AUDIENCE = "https://test.local/hello"

object TestKeys {
    private val keyPair = KeyPairGenerator.getInstance("RSA")
        .apply { initialize(2048) }
        .generateKeyPair()

    val publicKey: RSAPublicKey get() = keyPair.public as RSAPublicKey
    val privateKey: RSAPrivateKey get() = keyPair.private as RSAPrivateKey
}

fun testAuthConfig(
    users: Map<String, String> = mapOf(
        "abc" to "123",
        "admin" to "admin",
        "pos" to "pos",
        "delivery" to "delivery",
        "inhouse" to "inhouse",
        "warehouse" to "warehouse",
        "user" to "user",
    ),
    roles: Map<String, Set<String>> = emptyMap(),
    licenses: Map<String, Set<String>> = emptyMap(),
    /** Most e2e tests exercise pages without signing in; keep that working by default. */
    allowAnonymousModules: Boolean = true,
) = AuthConfig(
    issuer = TEST_ISSUER,
    audience = TEST_AUDIENCE,
    realm = "test",
    keyId = TEST_KEY_ID,
    users = users,
    roles = roles,
    licenses = licenses,
    allowAnonymousModules = allowAnonymousModules,
    signingKey = TestKeys.privateKey,
)

fun jsonEngine(
    status: HttpStatusCode = HttpStatusCode.OK,
    body: String = """{"token":"backend-token","roles":["pos"],"validUntil":123456789}""",
) =
    MockEngine {
        respond(
            content = body,
            status = status,
            headers = headersOf(HttpHeaders.ContentType, "application/json"),
        )
    }

fun testDependencies(
    backendEngine: MockEngine = jsonEngine(),
    auth: AuthConfig = testAuthConfig(),
    backendHost: String? = "backend.test",
    backendApi: sdui_frontend.backend.BackendApi = sdui_frontend.backend.MockBackendApi(),
    theme: sdui_frontend.theme.ThemeConfig = sdui_frontend.theme.ThemeSource.load(),
): ServerDependencies = ServerDependencies(
    backendClient = createBackendClient(backendEngine),
    auth = auth,
    backendHost = backendHost,
    theme = theme,
    backendApi = backendApi,
)

/** Signed JWT the test server accepts, carrying roles and module licenses. */
fun testToken(
    username: String = "abc",
    roles: List<String> = listOf("admin"),
    modules: List<String> = sdui_frontend.pages.ALL_MODULES.toList(),
): String = com.auth0.jwt.JWT.create()
    .withIssuer(TEST_ISSUER)
    .withAudience(TEST_AUDIENCE)
    .withKeyId(TEST_KEY_ID)
    .withClaim("username", username)
    .withClaim("roles", roles)
    .withClaim("licenses", modules)
    .withExpiresAt(java.util.Date(System.currentTimeMillis() + 60_000))
    .sign(com.auth0.jwt.algorithms.Algorithm.RSA256(TestKeys.publicKey, TestKeys.privateKey))

fun mockBackendClient(engine: MockEngine = jsonEngine()): HttpClient = createBackendClient(engine)
