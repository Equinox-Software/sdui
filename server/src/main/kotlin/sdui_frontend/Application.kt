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
import sdui_frontend.config.ServerDependencies
import sdui_frontend.plugins.configureMonitoring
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
    install(AutoHeadResponse)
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
    configureSecurity(dependencies.auth, authService)
    configureRouting(
        dependencies.backendClient,
        dependencies.backendHost,
        authService,
        dependencies.backendApi,
        dependencies.theme,
    )
}
