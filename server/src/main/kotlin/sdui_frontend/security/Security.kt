package sdui_frontend.security

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.auth.principal
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.plugins.ratelimit.RateLimitName
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.plugins.origin
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import sdui_frontend.login.UserLogin
import sdui_frontend.model.BackendError
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import kotlin.time.Duration.Companion.seconds

const val AUTH_JWT = "auth-jwt"
val AUTH_RATE_LIMIT = RateLimitName("auth")

fun Application.configureSecurity(
    auth: AuthConfig,
    authService: AuthService = AuthService(auth),
) {
    install(Authentication) {
        jwt(AUTH_JWT) {
            realm = auth.realm
            verifier(
                JWT.require(Algorithm.RSA256(auth.publicKey, null))
                    .withIssuer(auth.issuer)
                    .withAudience(auth.audience)
                    .acceptLeeway(3)
                    .build(),
            )
            validate { credential ->
                // Tokens without an expiry would be valid forever - refuse them.
                if (credential.expiresAt == null) return@validate null
                credential.payload.getClaim("username").asString()
                    ?.takeIf(String::isNotBlank)
                    ?.let { JWTPrincipal(credential.payload) }
            }
        }
    }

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

        authenticate(AUTH_JWT) {
            get("/hello") {
                val principal = call.principal<JWTPrincipal>()
                    ?: return@get call.respond(HttpStatusCode.Unauthorized)
                val username = principal.payload.getClaim("username").asString()
                val expiresIn = principal.expiresAt?.time?.minus(System.currentTimeMillis())
                call.respondText("Hello, $username! Token is expired at $expiresIn ms.")
            }
        }

        get("/.well-known/jwks.json") {
            call.respond(auth.publicKey.toJwks(auth.keyId))
        }
    }
}
