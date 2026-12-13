package sdui_backend.security

import at.favre.lib.crypto.bcrypt.BCrypt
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
    /** username to roles; defaults to the username itself. */
    val roles: Map<String, Set<String>> = emptyMap(),
    val signingKey: RSAPrivateKey,
) {
    /** Verification happens against the local key, so no JWKS round trip is needed. */
    val publicKey: RSAPublicKey = signingKey.toPublicKey()

    fun rolesOf(username: String): Set<String> = roles[username] ?: setOf(username)

    companion object
}

sealed interface LoginResult {
    data class Success(val token: String, val validUntil: Long, val roles: Set<String>) : LoginResult
    data object UnknownUser : LoginResult
    data object WrongPassword : LoginResult
}

class AuthService(
    private val config: AuthConfig,
    private val clock: Clock = Clock.systemUTC(),
) {
    private val passwordHashes: Map<String, String> =
        config.users.mapValues { (_, password) ->
            BCrypt.withDefaults().hashToString(BCRYPT_COST, password.toCharArray())
        }

    fun login(username: String, password: String): LoginResult {
        val hash = passwordHashes[username] ?: return LoginResult.UnknownUser
        if (!BCrypt.verifyer().verify(password.toCharArray(), hash).verified) {
            return LoginResult.WrongPassword
        }
        val roles = config.rolesOf(username)
        val expiresAt = clock.instant().plus(TOKEN_TTL)
        val token = JWT.create()
            .withAudience(config.audience)
            .withIssuer(config.issuer)
            .withKeyId(config.keyId)
            .withClaim("username", username)
            .withClaim("roles", roles.toList())
            .withExpiresAt(Date.from(expiresAt))
            .sign(Algorithm.RSA256(config.publicKey, config.signingKey))
        return LoginResult.Success(token, expiresAt.toEpochMilli(), roles)
    }

    private companion object {
        const val BCRYPT_COST = 10
        val TOKEN_TTL: Duration = Duration.ofMinutes(1)
    }
}
