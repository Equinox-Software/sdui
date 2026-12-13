package sdui_backend

import com.auth0.jwk.Jwk
import com.auth0.jwk.JwkProvider
import sdui_backend.config.AppDependencies
import sdui_backend.data.ProfileRepository
import sdui_backend.model.UserProfile
import sdui_backend.security.AuthConfig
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

class InMemoryProfileRepository : ProfileRepository {
    private val profiles = mutableMapOf<String, UserProfile>()

    override suspend fun create(id: String): UserProfile =
        UserProfile(id).also { profiles[id] = it }

    override suspend fun findById(id: String): UserProfile? = profiles[id]
}

fun testDependencies(
    profiles: ProfileRepository = InMemoryProfileRepository(),
    auth: AuthConfig = testAuthConfig(),
) = AppDependencies(profiles, auth)
