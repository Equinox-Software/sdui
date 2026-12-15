package sdui_frontend

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import sdui_frontend.security.AuthService
import sdui_frontend.security.LoginResult
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class AuthServiceTest {

    private val fixedInstant = Instant.now().truncatedTo(ChronoUnit.SECONDS)
    private val clock = Clock.fixed(fixedInstant, ZoneOffset.UTC)
    private val service = AuthService(testAuthConfig(), clock)

    @Test
    fun `login with valid credentials returns a verifiable token`() {
        val result = assertIs<LoginResult.Success>(service.login("abc", "123"))

        val decoded = JWT.require(Algorithm.RSA256(TestKeys.publicKey, null))
            .withIssuer(TEST_ISSUER)
            .withAudience(TEST_AUDIENCE)
            .build()
            .verify(result.token)

        assertEquals("abc", decoded.getClaim("username").asString())
        assertEquals(TEST_KEY_ID, decoded.keyId)
        assertEquals(Date.from(fixedInstant.plusSeconds(8 * 3600)), decoded.expiresAt)
        assertEquals(fixedInstant.plusSeconds(8 * 3600).toEpochMilli(), result.validUntil)
    }

    @Test
    fun `login with wrong password is rejected`() {
        assertEquals(LoginResult.WrongPassword, service.login("abc", "nope"))
    }

    @Test
    fun `login with unknown user is rejected`() {
        assertEquals(LoginResult.UnknownUser, service.login("ghost", "123"))
    }
}
