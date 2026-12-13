package sdui_frontend.plugins

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.path
import io.ktor.server.response.respond
import org.slf4j.event.Level
import sdui_frontend.model.BackendError

fun Application.configureMonitoring() {
    install(CallLogging) {
        level = Level.INFO
        filter { call -> call.request.path().startsWith("/") }
    }

    install(StatusPages) {
        exception<Throwable> { call, cause ->
            call.application.log.error("Unhandled exception for ${call.request.path()}", cause)
            call.respond(
                HttpStatusCode.InternalServerError,
                BackendError(HttpStatusCode.InternalServerError, cause.message ?: "Unexpected error"),
            )
        }
    }
}
