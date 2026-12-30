package sdui_frontend.security

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.plugins.ratelimit.RateLimitName
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.plugins.origin
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.util.AttributeKey
import sdui_frontend.login.UserLogin
import sdui_frontend.model.BackendError
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.auth0.jwt.interfaces.DecodedJWT
import com.auth0.jwt.interfaces.JWTVerifier
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.seconds

const val AUTH_JWT = "auth-jwt"
val AUTH_RATE_LIMIT = RateLimitName("auth")

/** Leeway shared by the JWT verifier and the cached-token expiry check. */
private const val JWT_LEEWAY_SECONDS = 3L
private const val JWT_LEEWAY_MILLIS = JWT_LEEWAY_SECONDS * 1000L

/**
 * Caches successful JWT verifications for the lifetime of the token (up to
 * the configured leeway). The client sends the same token with every request;
 * verifying the RSA signature on each of them is the most expensive part of an
 * authenticated request. Invalid or expired tokens are never cached; the cache
 * is bounded and evicts entries as soon as they pass their expiry.
 */
class CachedJwtVerifier(
    private val delegate: JWTVerifier,
    private val maxEntries: Int = 512,
    private val clock: () -> Long = System::currentTimeMillis,
) : JWTVerifier {

    private data class Verified(val decoded: DecodedJWT, val expiresAtMillis: Long)

    private val tokens = ConcurrentHashMap<String, Verified>()

    override fun verify(token: String): DecodedJWT {
        val now = clock()
        tokens[token]?.let { entry ->
            if (entry.expiresAtMillis > now) return entry.decoded
            tokens.remove(token, entry)
        }
        val decoded = delegate.verify(token)
        val expiresAt = decoded.expiresAt?.time ?: return decoded
        val cacheUntil = expiresAt + JWT_LEEWAY_MILLIS
        if (cacheUntil > now) {
            if (tokens.size >= maxEntries) {
                tokens.entries.removeIf { it.value.expiresAtMillis <= now }
                if (tokens.size >= maxEntries) tokens.clear()
            }
            tokens.putIfAbsent(token, Verified(decoded, cacheUntil))
        }
        return decoded
    }

    override fun verify(decodedJwt: DecodedJWT): DecodedJWT = delegate.verify(decodedJwt)

    internal fun sizeForTests(): Int = tokens.size
}

/** Verified caller identity parsed once per token. */
data class AuthenticatedUser(
    val username: String,
    val roles: Set<String>,
    val licenses: Set<String>?,
    val expiresAtMillis: Long,
)

/** Exact, collision-free cache identity: verified claims or a raw unguarded header. */
sealed interface RenderIdentity {
    data class Verified(val username: String, val roles: Set<String>, val licenses: Set<String>?) : RenderIdentity
    data class RawHeader(val value: String) : RenderIdentity
}

internal fun AuthenticatedUser.renderIdentity(): RenderIdentity =
    RenderIdentity.Verified(username, roles, licenses)

internal val authenticatedUserKey = AttributeKey<AuthenticatedUser>("sdui.authenticatedUser")

fun ApplicationCall.authenticatedUserOrNull(): AuthenticatedUser? = attributes.getOrNull(authenticatedUserKey)

private val authorizationHeaderKey = AttributeKey<String>("sdui.authorizationHeader")

/** Cache-key identity: verified claims once authenticated, else the raw header. */
internal fun ApplicationCall.renderIdentity(): RenderIdentity? =
    authenticatedUserOrNull()?.renderIdentity() ?: authorizationHeader()?.let(RenderIdentity::RawHeader)

/** The raw Authorization header, read from the CIO headers once per call. */
fun ApplicationCall.authorizationHeader(): String? {
    attributes.getOrNull(authorizationHeaderKey)?.let { return it }
    val header = request.headers[HttpHeaders.Authorization] ?: return null
    attributes.put(authorizationHeaderKey, header)
    return header
}

/**
 * Verifies Bearer tokens and caches the parsed identity for the token lifetime.
 * Repeated requests with the same token take one map lookup by the raw header,
 * skipping HTTP auth parsing, JWT payload decoding and claim deserialization.
 */
class JwtAuthenticator(
    auth: AuthConfig,
    private val maxEntries: Int = 512,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    val realm: String = auth.realm
    private val verifier = CachedJwtVerifier(
        JWT.require(Algorithm.RSA256(auth.publicKey, null))
            .withIssuer(auth.issuer)
            .withAudience(auth.audience)
            .acceptLeeway(JWT_LEEWAY_SECONDS)
            .build(),
        maxEntries,
        clock,
    )

    private data class CachedIdentity(val user: AuthenticatedUser, val validUntilMillis: Long)
    private val identities = ConcurrentHashMap<String, CachedIdentity>()

    fun authenticate(header: String): AuthenticatedUser? {
        val now = clock()
        identities[header]?.let { entry ->
            if (entry.validUntilMillis > now) return entry.user
            identities.remove(header, entry)
        }
        val token = extractBearerToken(header) ?: return null
        val decoded = try {
            verifier.verify(token)
        } catch (_: Exception) {
            return null
        }
        // Tokens without an expiry would be valid forever - refuse them.
        val expiresAt = decoded.expiresAt?.time ?: return null
        val username = decoded.getClaim("username")?.asString()?.takeIf { it.isNotBlank() } ?: return null
        val roles = decoded.claimStrings("roles") ?: setOf("user")
        val licenses = decoded.claimStrings("licenses")
        val user = AuthenticatedUser(username, roles, licenses, expiresAt)
        val validUntil = expiresAt + JWT_LEEWAY_MILLIS
        if (validUntil > now) {
            if (identities.size >= maxEntries) {
                identities.entries.removeIf { it.value.validUntilMillis <= now }
                if (identities.size >= maxEntries) identities.clear()
            }
            identities.putIfAbsent(header, CachedIdentity(user, validUntil))
        }
        return user
    }

    /** Optional auth for content routes: no header stays anonymous, a bad header is challenged. */
    suspend fun authenticateOptional(call: ApplicationCall): Boolean {
        val header = call.authorizationHeader() ?: return true
        val user = authenticate(header)
        if (user == null) {
            call.challengeUnauthorized(realm)
            return false
        }
        call.attributes.put(authenticatedUserKey, user)
        return true
    }

    /** Required auth: responds 401 and returns null when no valid token is present. */
    suspend fun require(call: ApplicationCall): AuthenticatedUser? {
        val header = call.authorizationHeader()
        val user = header?.let(::authenticate)
        if (user == null) {
            call.challengeUnauthorized(realm)
            return null
        }
        call.attributes.put(authenticatedUserKey, user)
        return user
    }

    internal fun identityCacheSizeForTests(): Int = identities.size
}

private fun DecodedJWT.claimStrings(name: String): Set<String>? {
    val claim = getClaim(name) ?: return null
    return try {
        claim.asList(String::class.java)?.toSet()
    } catch (_: Exception) {
        emptySet()
    }
}

internal fun extractBearerToken(header: String): String? {
    val length = header.length
    var i = 0
    while (i < length && header[i].isWhitespace()) i++
    val schemeStart = i
    while (i < length && !header[i].isWhitespace()) i++
    if (i - schemeStart != 6 || !header.regionMatches(schemeStart, "Bearer", 0, 6, ignoreCase = true)) return null
    while (i < length && header[i].isWhitespace()) i++
    if (i >= length) return null
    var end = length
    while (end > i && header[end - 1].isWhitespace()) end--
    return header.substring(i, end)
}

internal suspend fun ApplicationCall.challengeUnauthorized(realm: String) {
    response.header(HttpHeaders.WWWAuthenticate, "Bearer realm=$realm")
    respond(HttpStatusCode.Unauthorized)
}

fun Application.configureSecurity(
    auth: AuthConfig,
    authService: AuthService = AuthService(auth),
    authenticator: JwtAuthenticator = JwtAuthenticator(auth),
) {
    install(RateLimit) {
        register(AUTH_RATE_LIMIT) {
            rateLimiter(limit = System.getenv("AUTH_RATE_LIMIT_PER_MIN")?.toIntOrNull() ?: 20, refillPeriod = 60.seconds)
            requestKey { call -> call.request.origin.remoteAddress }
        }
    }

    routing {
        route("auth2") {
            rateLimit(AUTH_RATE_LIMIT) {
                post("login") {
                    val user = call.receive<UserLogin>()
                    when (val result = authService.login(user.username, user.password)) {
                        is LoginResult.Success -> call.respond(mapOf("token" to result.token))
                        LoginResult.WrongPassword -> call.respond(
                            HttpStatusCode.Unauthorized,
                            BackendError(HttpStatusCode.Unauthorized, "Incorrect Password."),
                        )
                        LoginResult.UnknownUser -> call.respond(
                            HttpStatusCode.BadRequest,
                            BackendError(HttpStatusCode.BadRequest, "No user ${user.username} exists."),
                        )
                    }
                }
            }
        }

        get("/hello") {
            val user = authenticator.require(call) ?: return@get
            val expiresIn = user.expiresAtMillis.minus(System.currentTimeMillis())
            call.respondText("Hello, ${user.username}! Token is expired at $expiresIn ms.")
        }

        get("/.well-known/jwks.json") {
            call.respond(auth.publicKey.toJwks(auth.keyId))
        }
    }
}
