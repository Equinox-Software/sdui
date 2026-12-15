package sdui_frontend.security

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import sdui_frontend.pages.ALL_MODULES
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
    /**
     * username to the modules the customer actually bought. This is the
     * authoritative entitlement: it goes into the signed JWT and the backend
     * checks it on every content request. A user without an entry has no
     * entitlements (fail closed).
     */
    val licenses: Map<String, Set<String>> = emptyMap(),
    /**
     * Test/demo affordance: allow unauthenticated callers to use every module.
     * Real deployments leave this off - customers always have a token, so
     * dropping credentials cannot bypass a license check.
     */
    val allowAnonymousModules: Boolean = false,
    val signingKey: RSAPrivateKey,
) {
    /** Verification happens against the local key, so no JWKS round trip is needed. */
    val publicKey: RSAPublicKey = signingKey.toPublicKey()

    fun rolesOf(username: String): Set<String> = roles[username] ?: setOf(username)

    fun licensesOf(username: String): Set<String> =
        licenses[username] ?: if (allowAnonymousModules) ALL_MODULES else emptySet()

    companion object
}

sealed interface LoginResult {
    data class Success(
        val token: String,
        val validUntil: Long,
        val roles: Set<String>,
        val licenses: Set<String>,
    ) : LoginResult
    data object UnknownUser : LoginResult
    data object WrongPassword : LoginResult
}

class AuthService(
    private val config: AuthConfig,
    private val clock: Clock = Clock.systemUTC(),
) {
    fun login(username: String, password: String): LoginResult {
        val expectedPassword = config.users[username] ?: return LoginResult.UnknownUser
        // Constant-time comparison: a plain equals leaks how much of the
        // password matched through its timing.
        val matches = java.security.MessageDigest.isEqual(
            expectedPassword.toByteArray(Charsets.UTF_8),
            password.toByteArray(Charsets.UTF_8),
        )
        if (!matches) return LoginResult.WrongPassword

        val roles = config.rolesOf(username)
        val licenses = config.licensesOf(username)
        val expiresAt = clock.instant().plus(TOKEN_TTL)
        val token = JWT.create()
            .withAudience(config.audience)
            .withIssuer(config.issuer)
            .withKeyId(config.keyId)
            .withClaim("username", username)
            .withClaim("roles", roles.toList())
            .withClaim("licenses", licenses.toList())
            .withExpiresAt(Date.from(expiresAt))
            .sign(Algorithm.RSA256(config.publicKey, config.signingKey))
        return LoginResult.Success(token, expiresAt.toEpochMilli(), roles, licenses)
    }

    private companion object {
        val TOKEN_TTL: Duration = Duration.ofHours(8)
    }
}
