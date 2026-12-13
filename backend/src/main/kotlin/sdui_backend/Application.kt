package sdui_backend

import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.autohead.AutoHeadResponse
import io.ktor.server.plugins.compression.Compression
import io.ktor.server.plugins.compression.deflate
import io.ktor.server.plugins.compression.gzip
import io.ktor.server.plugins.compression.minimumSize
import sdui_backend.config.AppDependencies
import sdui_backend.plugins.configureMonitoring
import sdui_backend.plugins.configureRouting
import sdui_backend.plugins.configureSerialization
import sdui_backend.security.configureSecurity

fun main() {
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    embeddedServer(CIO, port = port, module = Application::module).start(wait = true)
}

fun Application.module() = module(AppDependencies.fromEnvironment())

fun Application.module(dependencies: AppDependencies) {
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
    configureSecurity(dependencies.auth)
    configureRouting(dependencies.profiles)
}
