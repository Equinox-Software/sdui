package sdui_frontend

import io.ktor.server.application.Application
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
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
    configureSecurity(dependencies.auth)
    configureRouting(dependencies.backendClient)
}
