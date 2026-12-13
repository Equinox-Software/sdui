package sdui_backend.plugins

import io.ktor.resources.Resource
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.http.content.singlePageApplication
import io.ktor.server.request.receive
import io.ktor.server.resources.Resources
import io.ktor.server.resources.get
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import io.ktor.server.routing.routing
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.install
import sdui_backend.data.ProfileRepository

@Resource("/location/{name}")
class MyLocation(val name: String, val arg1: Int = 42, val arg2: String = "default")

@Resource("/type/{name}")
data class Type(val name: String) {
    @Resource("/edit")
    data class Edit(val type: Type)

    @Resource("/list/{page}")
    data class List(val type: Type, val page: Int)
}

@Resource("/profile/{id}")
data class UserProfileLocation(val id: String)

fun Application.configureRouting(profiles: ProfileRepository) {
    install(Resources)

    routing {
        get("/") {
            call.respondText("Hello World!")
        }
        get("/json/kotlinx-serialization") {
            call.respond(mapOf("hello" to "world"))
        }
        get<MyLocation> {
            call.respondText("Location: name=${it.name}, arg1=${it.arg1}, arg2=${it.arg2}")
        }
        get<Type.Edit> {
            call.respondText("Inside $it")
        }
        get<Type.List> {
            call.respondText("Inside $it")
        }

        get("/profile/{id}/createGET") {
            val id = call.parameters["id"] ?: return@get call.respond(HttpStatusCode.BadRequest)
            call.respondData(runCatching { profiles.create(id) }.getOrElse { throw it }, "Couldn't create profile.")
        }

        get<UserProfileLocation> {
            call.respondData(
                profiles.findById(it.id),
                "UserProfile with ID ${it.id} does not exist.",
            )
        }

        put("/profile/{id}/create") {
            val id = call.parameters["id"] ?: return@put call.respond(HttpStatusCode.BadRequest)
            call.respondData(profiles.create(id), "Couldn't create profile.")
        }
    }
}

/**
 * Responds with [value] or a 404 carrying [message]. Exceptions propagate to the
 * StatusPages plugin, which turns them into 500 responses.
 */
suspend inline fun <reified T : Any> ApplicationCall.respondData(value: T?, message: String) {
    if (value != null) respond(value) else respond(HttpStatusCode.NotFound, message)
}
