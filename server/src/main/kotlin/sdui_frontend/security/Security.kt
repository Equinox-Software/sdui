package sdui_frontend.security

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import sdui_frontend.login.UserLogin
import sdui_frontend.model.BackendError
import java.io.File

const val AUTH_JWT = "auth-jwt"

fun Application.configureSecurity(
    auth: AuthConfig,
    authService: AuthService = AuthService(auth),
) {
    install(Authentication) {
        jwt(AUTH_JWT) {
            realm = auth.realm
            verifier(auth.jwkProvider, auth.issuer) {
                acceptLeeway(3)
            }
            validate { credential ->
                credential.payload.getClaim("username").asString()
                    ?.takeIf(String::isNotBlank)
                    ?.let { JWTPrincipal(credential.payload) }
            }
        }
    }

    routing {
        route("auth2") {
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
            call.respondFile(File("certs/jwks.json"))
        }
    }
}
