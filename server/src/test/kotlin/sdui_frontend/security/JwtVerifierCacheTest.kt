package sdui_frontend.security

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.auth0.jwt.exceptions.JWTVerificationException
import com.auth0.jwt.interfaces.DecodedJWT
import com.auth0.jwt.interfaces.JWTVerifier
import sdui_frontend.testAuthConfig
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class JwtVerifierCacheTest {

    private class CountingVerifier(private val inner: JWTVerifier) : JWTVerifier {
        var calls = 0
        override fun verify(token: String): DecodedJWT {
            calls++
            return inner.verify(token)
        }
        override fun verify(jwt: DecodedJWT): DecodedJWT {
            calls++
            return inner.verify(jwt)
        }
    }

    private fun verifierFor(config: sdui_frontend.security.AuthConfig): CountingVerifier =
        CountingVerifier(
            JWT.require(Algorithm.RSA256(config.publicKey, null))
                .withIssuer(config.issuer)
                .withAudience(config.audience)
                .acceptLeeway(3)
                .build(),
        )

    @Test
    fun `a valid token is verified once and then served from the cache`() {
        val config = testAuthConfig(users = mapOf("abc" to "123"))
        val token = (AuthService(config).login("abc", "123") as LoginResult.Success).token
        val delegate = verifierFor(config)
        val cache = CachedJwtVerifier(delegate)

        val first = cache.verify(token)
        val second = cache.verify(token)

        assertEquals(1, delegate.calls)
        assertEquals(first.token, second.token)
        assertEquals(1, cache.sizeForTests())
    }

    @Test
    fun `invalid tokens are rejected and never cached`() {
        val config = testAuthConfig(users = mapOf("abc" to "123"))
        val delegate = verifierFor(config)
        val cache = CachedJwtVerifier(delegate)

        assertFailsWith<JWTVerificationException> { cache.verify("not-a-jwt") }
        assertFailsWith<JWTVerificationException> { cache.verify("not-a-jwt") }

        assertEquals(2, delegate.calls)
        assertEquals(0, cache.sizeForTests())
    }

    @Test
    fun `a cached token is verified again once it passes its expiry and leeway`() {
        val config = testAuthConfig(users = mapOf("abc" to "123"))
        val now = System.currentTimeMillis()
        val expiresAt = now + 60_000
        val token = JWT.create()
            .withIssuer(config.issuer)
            .withAudience(config.audience)
            .withClaim("username", "abc")
            .withExpiresAt(Date(expiresAt))
            .sign(Algorithm.RSA256(config.publicKey, config.signingKey))
        val delegate = verifierFor(config)
        var clock = now
        val cache = CachedJwtVerifier(delegate, clock = { clock })

        cache.verify(token)
        cache.verify(token)
        assertEquals(1, delegate.calls)

        clock = expiresAt + 4_000
        cache.verify(token)
        assertEquals(2, delegate.calls)
    }

    @Test
    fun `the cache is bounded under token churn`() {
        val config = testAuthConfig(users = mapOf("abc" to "123"))
        val delegate = verifierFor(config)
        val cache = CachedJwtVerifier(delegate, maxEntries = 2, clock = { System.currentTimeMillis() })
        val tokens = (0 until 5).map { index ->
            JWT.create()
                .withIssuer(config.issuer)
                .withAudience(config.audience)
                .withClaim("username", "user-$index")
                .withExpiresAt(Date(System.currentTimeMillis() + 60_000))
                .sign(Algorithm.RSA256(config.publicKey, config.signingKey))
        }

        tokens.forEach { cache.verify(it) }

        assertTrue(cache.sizeForTests() <= 2, "cache size ${cache.sizeForTests()}")
    }
}
