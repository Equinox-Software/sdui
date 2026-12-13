package sdui_backend.util

import io.ktor.http.HttpMethod
import io.ktor.server.auth.authenticate
import io.ktor.server.routing.Route
import io.ktor.server.routing.method
import io.ktor.server.routing.route

data class InterceptorsContainer(
    val single: CallHandler,
    val multiple: CallHandler,
) {
    fun toRoute(
        entityPath: String,
        httpMethod: HttpMethod,
        isAuthenticated: Boolean,
        authNames: List<String?>,
    ): Route.() -> Unit = if (isAuthenticated) {
        { authenticate(*authNames.toTypedArray(), build = buildRoutes(entityPath, httpMethod)) }
    } else {
        { buildRoutes(entityPath, httpMethod)() }
    }

    private fun buildRoutes(collectionPath: String, httpMethod: HttpMethod): Route.() -> Unit = {
        route(collectionPath) {
            route("{${MongoDBRepositories.collectionIdTag}}") {
                method(httpMethod) { handle { call.single() } }
            }
            method(httpMethod) { handle { call.multiple() } }
        }
    }
}
