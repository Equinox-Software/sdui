package sdui_frontend

import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.autohead.AutoHeadResponse
import io.ktor.server.plugins.compression.Compression
import io.ktor.server.plugins.compression.deflate
import io.ktor.server.plugins.compression.gzip
import io.ktor.server.plugins.compression.minimumSize
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import sdui_frontend.config.ServerDependencies
import sdui_frontend.plugins.configureMonitoring
import sdui_frontend.plugins.configureTracing
import sdui_frontend.plugins.configureRouting
import sdui_frontend.plugins.configureSerialization
import sdui_frontend.security.configureSecurity

fun main() {
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    embeddedServer(CIO, port = port, module = Application::module).start(wait = true)
}

fun Application.module() = module(ServerDependencies.fromEnvironment())

fun Application.module(dependencies: ServerDependencies) {
    configureSerialization()
    configureMonitoring()
    configureTracing()
    install(AutoHeadResponse)
    // The KMP web client runs on a different origin; auth is a Bearer header (no cookies), so any host is fine.
    install(CORS) {
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Options)
        allowHeader(HttpHeaders.Authorization)
        allowHeader(HttpHeaders.ContentType)
        allowHeader(HttpHeaders.AcceptLanguage)
        allowHeader(sdui_frontend.plugins.SduiVersion.CLIENT_VERSION_HEADER)
        // The web client sends the viewport bucket on content requests once it
        // knows the window size; without this the preflight for every module
        // page fails (403, no ACAO header) and the browser blocks the request.
        allowHeader(sdui_frontend.plugins.SduiVersion.VIEWPORT_HEADER)
        allowHeader(HttpHeaders.XRequestId)
        // The wasm SSE client sends these cache/reconnect headers on its
        // preflight; without them the browser blocks /events/* (403, no ACAO).
        allowHeader(HttpHeaders.CacheControl)
        allowHeader("Last-Event-ID")
        allowHeader("X-Requested-With")
        exposeHeader(HttpHeaders.XRequestId)
        anyHost()
    }
    install(Compression) {
        gzip {
            priority = 1.0
            minimumSize(1024)
        }
        deflate {
            priority = 0.5
            minimumSize(1024)
        }
    }
    val authService = sdui_frontend.security.AuthService(dependencies.auth)
    val authenticator = sdui_frontend.security.JwtAuthenticator(dependencies.auth)
    configureSecurity(dependencies.auth, authService, authenticator)
    configureRouting(
        dependencies.backendClient,
        dependencies.backendHost,
        authService,
        authenticator,
        dependencies.backendApi,
        dependencies.theme,
        dependencies.auth.allowAnonymousModules,
    )
}
