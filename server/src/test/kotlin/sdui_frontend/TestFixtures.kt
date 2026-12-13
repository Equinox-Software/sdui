package sdui_frontend

import com.auth0.jwk.Jwk
import com.auth0.jwk.JwkProvider
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import sdui_frontend.config.ServerDependencies
import sdui_frontend.network.createBackendClient
import sdui_frontend.security.AuthConfig
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.util.Base64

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

private fun BigInteger.toBase64Url(): String =
    Base64.getUrlEncoder().withoutPadding()
        .encodeToString(toByteArray().dropWhile { it == 0.toByte() }.toByteArray())

fun testJwk(kid: String = TEST_KEY_ID): Jwk = Jwk.fromValues(
    mapOf(
        "kty" to "RSA",
        "kid" to kid,
        "use" to "sig",
        "alg" to "RS256",
        "n" to TestKeys.publicKey.modulus.toBase64Url(),
        "e" to TestKeys.publicKey.publicExponent.toBase64Url(),
    ),
)

class StaticJwkProvider(private val jwk: Jwk) : JwkProvider {
    override fun get(kid: String?): Jwk = jwk
}

fun testAuthConfig(users: Map<String, String> = mapOf("abc" to "123")) = AuthConfig(
    issuer = TEST_ISSUER,
    audience = TEST_AUDIENCE,
    realm = "test",
    keyId = TEST_KEY_ID,
    users = users,
    jwkProvider = StaticJwkProvider(testJwk()),
    signingKey = TestKeys.privateKey,
)

fun jsonEngine(status: HttpStatusCode = HttpStatusCode.OK, body: String = """{"token":"backend-token"}""") =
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
): ServerDependencies = ServerDependencies(
    backendClient = createBackendClient(backendEngine),
    auth = auth,
)

fun mockBackendClient(engine: MockEngine = jsonEngine()): HttpClient = createBackendClient(engine)
