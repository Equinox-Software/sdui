package sdui_backend.util

import com.mongodb.kotlin.client.coroutine.MongoDatabase
import io.ktor.http.HttpMethod
import io.ktor.server.application.Application
import io.ktor.server.application.log
import io.ktor.server.routing.Route
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import org.slf4j.Logger

/**
 * Small DSL to expose Mongo collections as REST endpoints.
 *
 * ```
 * mongoRepositories {
 *     collection<UserProfile>(database) {
 *         addEndpoints(HttpMethod.Get, HttpMethod.Post)
 *     }
 * }
 * ```
 */
class MongoDBRepositories private constructor(val configuration: Configuration) {

    companion object {
        internal const val collectionIdTag = "collectionIdTag"
    }

    @MongoDBRepositoriesDSL
    class Configuration(val logger: Logger) {

        @PublishedApi
        internal val entitiesConfigurationMap: MutableMap<Pair<String, HttpMethod>, Route.() -> Unit> =
            mutableMapOf()

        internal val builtRoutes
            get() = entitiesConfigurationMap.values.toList()

        var repositoryPath: String = "repositories"
            set(value) {
                require(value.withoutWhitespaces.isNotBlank()) { "Repository path cannot be blank or empty" }
                field = value
            }

        inline fun <reified T : Any> collection(
            database: MongoDatabase,
            collectionName: String = T::class.simpleName!!.lowercase(),
            httpMethodsConf: CollectionSetup<T>.() -> Unit,
        ) {
            CollectionSetup<T>(collectionName)
                .apply(httpMethodsConf)
                .apply {
                    require(collectionPath.withoutWhitespaces.isNotBlank()) {
                        "${T::class.simpleName} path cannot be blank or empty"
                    }
                    this@Configuration.logger.info("Building methods for entity ${T::class.simpleName}:")
                    configuredMethods.forEach { (httpMethod, behaviour) ->
                        this@Configuration.entitiesConfigurationMap[collectionPath.withoutWhitespaces, httpMethod] =
                            getRouteActions(
                                httpMethod,
                                collectionName,
                                database,
                                behaviour.dataInterceptor,
                            ).toRoute(
                                collectionPath.withoutWhitespaces,
                                httpMethod,
                                behaviour.isAuthenticated,
                                behaviour.authNames,
                            )
                        this@Configuration.logger.info(
                            "     - ${httpMethod.value.padEnd(7)} | ${this@Configuration.repositoryPath}/${collectionPath.withoutWhitespaces} " +
                                "| Authentication realm/s: ${behaviour.authNames.joinToString { it ?: "Default" }}",
                        )
                    }
                }
        }

        @MongoDBRepositoriesDSL
        class CollectionSetup<T : Any>(
            var collectionPath: String,
        ) {

            @PublishedApi
            internal val configuredMethods = mutableMapOf<HttpMethod, Behaviour<T>>()

            fun addEndpoint(httpMethod: HttpMethod, behaviourConfiguration: Behaviour<T>.() -> Unit = {}) {
                configuredMethods[httpMethod] = Behaviour<T>().apply(behaviourConfiguration)
            }

            fun addEndpoints(vararg httpMethods: HttpMethod, behaviourConfiguration: Behaviour<T>.() -> Unit = {}) =
                httpMethods.forEach { addEndpoint(it, behaviourConfiguration) }

            data class Behaviour<T : Any>(
                var isAuthenticated: Boolean = false,
                var authNames: List<String?> = mutableListOf(null),
                var dataInterceptor: DataInterceptor<T> = { it },
            )
        }
    }
}

/** Installs the routes configured by [MongoDBRepositories.Configuration] into this application. */
fun Application.mongoRepositories(configure: MongoDBRepositories.Configuration.() -> Unit) {
    val configuration = MongoDBRepositories.Configuration(log).apply(configure)
    routing {
        configuration.builtRoutes.forEach {
            route(configuration.repositoryPath, it)
        }
    }
}
