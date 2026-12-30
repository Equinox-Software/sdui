package sdui_frontend.security

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import sdui_frontend.TEST_AUDIENCE
import sdui_frontend.TEST_ISSUER
import sdui_frontend.TEST_KEY_ID
import sdui_frontend.TestKeys
import sdui_frontend.testAuthConfig
import sdui_frontend.testToken
import java.util.Date
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class JwtAuthenticatorTest {

    @Test
    fun `bearer header parsing matches the supported forms`() {
        assertEquals("token", extractBearerToken("Bearer token"))
        assertEquals("token", extractBearerToken("bearer token"))
        assertEquals("token", extractBearerToken("BEARER   token  "))
        assertEquals("token", extractBearerToken("   Bearer token"))
        assertEquals("a.b.c", extractBearerToken("Bearer a.b.c"))
        assertNull(extractBearerToken("Basic abc"))
        assertNull(extractBearerToken("Bearer"))
        assertNull(extractBearerToken("Bearer   "))
        assertNull(extractBearerToken(""))
        assertNull(extractBearerToken("BearerX token"))
        assertEquals("a b", extractBearerToken("Bearer a b"))
    }

    @Test
    fun `repeated authentication reuses the parsed identity`() {
        val authenticator = JwtAuthenticator(testAuthConfig())
        val token = testToken(username = "ana", roles = listOf("admin", "pos"), modules = listOf("pos", "warehouse"))
        val header = "Bearer $token"

        val first = assertNotNull(authenticator.authenticate(header))
        assertEquals("ana", first.username)
        assertEquals(setOf("admin", "pos"), first.roles)
        assertEquals(setOf("pos", "warehouse"), first.licenses)
        assertEquals(1, authenticator.identityCacheSizeForTests())

        val second = authenticator.authenticate(header)
        assertSame(first, second)
        // Alternate spacing is a different raw header key but the same verified identity.
        val spaced = assertNotNull(authenticator.authenticate("Bearer   $token"))
        assertEquals(first, spaced)
        assertEquals(2, authenticator.identityCacheSizeForTests())
    }

    @Test
    fun `render identity ignores token spelling and expiry but distinguishes claims`() {
        val now = System.currentTimeMillis()
        val authenticator = JwtAuthenticator(testAuthConfig(), clock = { now })
        fun token(exp: Long) = JWT.create()
            .withIssuer(TEST_ISSUER)
            .withAudience(TEST_AUDIENCE)
            .withKeyId(TEST_KEY_ID)
            .withClaim("username", "ana")
            .withClaim("roles", listOf("admin", "pos"))
            .withClaim("licenses", listOf("pos", "warehouse"))
            .withExpiresAt(Date(now + exp))
            .sign(Algorithm.RSA256(TestKeys.publicKey, TestKeys.privateKey))

        val first = assertNotNull(authenticator.authenticate("Bearer ${token(60_000)}"))
        val second = assertNotNull(authenticator.authenticate("Bearer   ${token(120_000)}"))
        assertEquals(first.renderIdentity(), second.renderIdentity())
        assertTrue(first.renderIdentity() is RenderIdentity.Verified)
        // Structured identity has no delimiter-joining collisions.
        assertNotEquals(
            RenderIdentity.Verified("ana", setOf("a,b"), emptySet()),
            RenderIdentity.Verified("ana", setOf("a", "b"), emptySet()),
        )
        assertNotEquals(
            RenderIdentity.Verified("ana", setOf("admin"), setOf("~")),
            RenderIdentity.Verified("ana", setOf("admin"), null),
        )
        assertTrue(
            RenderIdentity.RawHeader("I:ana|admin|pos") !=
                RenderIdentity.Verified("ana", setOf("admin"), setOf("pos")),
        )
    }

    @Test
    fun `expired tokens within the leeway stop authenticating after the leeway`() {
        val authenticator = JwtAuthenticator(testAuthConfig())
        val almostExpired = JWT.create()
            .withIssuer(TEST_ISSUER)
            .withAudience(TEST_AUDIENCE)
            .withKeyId(TEST_KEY_ID)
            .withClaim("username", "ana")
            .withExpiresAt(Date(System.currentTimeMillis() - 2_000))
            .sign(Algorithm.RSA256(TestKeys.publicKey, TestKeys.privateKey))
        val header = "Bearer $almostExpired"
        assertNotNull(authenticator.authenticate(header))
        assertEquals(1, authenticator.identityCacheSizeForTests())
        Thread.sleep(1_200)
        assertNull(authenticator.authenticate(header))
        assertEquals(0, authenticator.identityCacheSizeForTests())
    }

    @Test
    fun `invalid tokens and missing claims are rejected without caching`() {
        val now = System.currentTimeMillis()
        val authenticator = JwtAuthenticator(testAuthConfig(), clock = { now })

        assertNull(authenticator.authenticate("Bearer not-a-jwt"))
        assertNull(authenticator.authenticate("Basic abc"))
        assertEquals(0, authenticator.identityCacheSizeForTests())

        val forever = JWT.create()
            .withIssuer(TEST_ISSUER)
            .withAudience(TEST_AUDIENCE)
            .withKeyId(TEST_KEY_ID)
            .withClaim("username", "ana")
            .sign(Algorithm.RSA256(TestKeys.publicKey, TestKeys.privateKey))
        assertNull(authenticator.authenticate("Bearer $forever"))
        assertEquals(0, authenticator.identityCacheSizeForTests())

        val noUsername = JWT.create()
            .withIssuer(TEST_ISSUER)
            .withAudience(TEST_AUDIENCE)
            .withKeyId(TEST_KEY_ID)
            .withExpiresAt(Date(now + 60_000))
            .sign(Algorithm.RSA256(TestKeys.publicKey, TestKeys.privateKey))
        assertNull(authenticator.authenticate("Bearer $noUsername"))
        assertEquals(0, authenticator.identityCacheSizeForTests())

        val blankUsername = JWT.create()
            .withIssuer(TEST_ISSUER)
            .withAudience(TEST_AUDIENCE)
            .withKeyId(TEST_KEY_ID)
            .withClaim("username", " ")
            .withExpiresAt(Date(now + 60_000))
            .sign(Algorithm.RSA256(TestKeys.publicKey, TestKeys.privateKey))
        assertNull(authenticator.authenticate("Bearer $blankUsername"))
        assertEquals(0, authenticator.identityCacheSizeForTests())
    }

    @Test
    fun `claims default like the previous request helpers`() {
        val now = System.currentTimeMillis()
        val authenticator = JwtAuthenticator(testAuthConfig(), clock = { now })
        val token = JWT.create()
            .withIssuer(TEST_ISSUER)
            .withAudience(TEST_AUDIENCE)
            .withKeyId(TEST_KEY_ID)
            .withClaim("username", "bob")
            .withExpiresAt(Date(now + 60_000))
            .sign(Algorithm.RSA256(TestKeys.publicKey, TestKeys.privateKey))

        val user = assertNotNull(authenticator.authenticate("Bearer $token"))
        assertEquals("bob", user.username)
        assertEquals(setOf("user"), user.roles)
        assertNull(user.licenses)
    }

    @Test
    fun `identity cache is bounded`() {
        val now = System.currentTimeMillis()
        val authenticator = JwtAuthenticator(testAuthConfig(), maxEntries = 2, clock = { now })
        assertNotNull(authenticator.authenticate("Bearer ${testToken(username = "one")}"))
        assertNotNull(authenticator.authenticate("Bearer ${testToken(username = "two")}"))
        assertNotNull(authenticator.authenticate("Bearer ${testToken(username = "three")}"))
        assertTrue(authenticator.identityCacheSizeForTests() <= 2)
    }

    @Test
    fun `concurrent authentication returns the same identity`() {
        val authenticator = JwtAuthenticator(testAuthConfig())
        val token = testToken(username = "concurrent")
        val header = "Bearer $token"
        val pool = Executors.newFixedThreadPool(8)
        try {
            val tasks = (0 until 64).map {
                Callable {
                    val user = assertNotNull(authenticator.authenticate(header))
                    assertEquals("concurrent", user.username)
                    user
                }
            }
            val users = pool.invokeAll(tasks).map { it.get() }
            assertTrue(users.all { it.username == "concurrent" })
        } finally {
            pool.shutdownNow()
        }
    }
}
