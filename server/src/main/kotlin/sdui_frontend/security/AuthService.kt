package sdui_frontend.security

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.time.Clock
import java.time.Duration
import java.util.Date

data class AuthConfig(
    val issuer: String,
    val audience: String,
    val realm: String,
    val keyId: String,
    /** username to plain-text password, demo purposes only. */
    val users: Map<String, String>,
    val signingKey: RSAPrivateKey,
) {
    /** Verification happens against the local key, so no JWKS round trip is needed. */
    val publicKey: RSAPublicKey = signingKey.toPublicKey()

    companion object
}

sealed interface LoginResult {
    data class Success(val token: String, val validUntil: Long) : LoginResult
    data object UnknownUser : LoginResult
    data object WrongPassword : LoginResult
}

class AuthService(
    private val config: AuthConfig,
    private val clock: Clock = Clock.systemUTC(),
) {
    fun login(username: String, password: String): LoginResult {
        val expectedPassword = config.users[username] ?: return LoginResult.UnknownUser
        if (password != expectedPassword) return LoginResult.WrongPassword

        val expiresAt = clock.instant().plus(TOKEN_TTL)
        val token = JWT.create()
            .withAudience(config.audience)
            .withIssuer(config.issuer)
            .withKeyId(config.keyId)
            .withClaim("username", username)
            .withExpiresAt(Date.from(expiresAt))
            .sign(Algorithm.RSA256(config.publicKey, config.signingKey))
        return LoginResult.Success(token, expiresAt.toEpochMilli())
    }

    private companion object {
        val TOKEN_TTL: Duration = Duration.ofMinutes(1)
    }
}
