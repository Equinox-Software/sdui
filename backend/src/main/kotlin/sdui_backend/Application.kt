package sdui_backend

import io.ktor.server.application.Application
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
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
    configureSecurity(dependencies.auth)
    configureRouting(dependencies.profiles)
}
