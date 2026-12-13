package sdui_backend.util

import com.mongodb.client.model.Filters
import com.mongodb.kotlin.client.coroutine.MongoDatabase
import io.ktor.http.HttpMethod
import io.ktor.http.HttpMethod.Companion.Delete
import io.ktor.http.HttpMethod.Companion.Get
import io.ktor.http.HttpMethod.Companion.Post
import io.ktor.http.HttpMethod.Companion.Put
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.method
import io.ktor.server.routing.route
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import sdui_backend.util.EndpointMultiplicity.MULTIPLE
import sdui_backend.util.EndpointMultiplicity.SINGLE
import sdui_backend.util.MongoDBRepositories.Configuration.CollectionSetup.Behaviour

@DslMarker
annotation class MongoDBRepositoriesDSL

val String.withoutWhitespaces
    get() = filter { !it.isWhitespace() }

enum class EndpointMultiplicity {
    SINGLE,
    MULTIPLE,
}

typealias CallHandler = suspend ApplicationCall.() -> Unit

val ApplicationCall.documentId
    get() = parameters[MongoDBRepositories.collectionIdTag]
        ?: error("Missing ${MongoDBRepositories.collectionIdTag} from url")

suspend fun ApplicationCall.receiveEntityIds() = receive<List<String>>()

@PublishedApi
internal inline fun <reified T : Any> getRouteActions(
    httpMethod: HttpMethod,
    collectionName: String,
    database: MongoDatabase,
    crossinline customAction: DataInterceptor<T>,
): InterceptorsContainer {
    val single = getRouteActions(SINGLE, httpMethod, database, collectionName, customAction)
    val multiple = getRouteActions(MULTIPLE, httpMethod, database, collectionName, customAction)
    return InterceptorsContainer(single, multiple)
}

@PublishedApi
internal inline fun <reified T : Any> getRouteActions(
    endpointMultiplicity: EndpointMultiplicity,
    httpMethod: HttpMethod,
    database: MongoDatabase,
    collectionName: String,
    crossinline customAction: DataInterceptor<T>,
): CallHandler = when (endpointMultiplicity) {
    SINGLE -> when (httpMethod) {
        Get -> httpGetDefaultSingleItemBehaviour<T>(database, collectionName, customAction)
        Post -> httpPostDefaultSingleItemBehaviour<T>(database, collectionName, customAction)
        Put -> httpPutDefaultSingleItemBehaviour<T>(database, collectionName, customAction)
        Delete -> httpDeleteDefaultSingleItemBehaviour<T>(database, collectionName, customAction)
        else -> error("Defaults handle only GET, POST, PUT and DELETE")
    }
    MULTIPLE -> when (httpMethod) {
        Get -> httpGetDefaultMultipleItemBehaviour<T>(database, collectionName, customAction)
        Post -> httpPostDefaultMultipleItemBehaviour<T>(database, collectionName, customAction)
        Put -> httpPutDefaultMultipleItemBehaviour<T>(database, collectionName, customAction)
        Delete -> httpDeleteDefaultMultipleItemBehaviour<T>(database, collectionName, customAction)
        else -> error("Defaults handle only GET, POST, PUT and DELETE")
    }
}

@PublishedApi
internal inline fun <reified T : Any> httpDeleteDefaultMultipleItemBehaviour(
    database: MongoDatabase,
    collectionName: String,
    crossinline customAction: DataInterceptor<T>,
): CallHandler = {
    val collection = database.getCollection<T>(collectionName)
    receiveEntityIds().asFlow()
        .map { collection.find(Filters.eq("_id", it)).firstOrNull() }
        .filterNotNull()
        .map { customAction(it) }
        .filterNotNull()
        .map { collection.deleteOne(Filters.eq("_id", it)) }
        .toList()
    respond(HttpStatusCode.OK)
}

@PublishedApi
internal inline fun <reified T : Any> httpPutDefaultMultipleItemBehaviour(
    database: MongoDatabase,
    collectionName: String,
    crossinline customAction: DataInterceptor<T>,
): CallHandler = {
    val collection = database.getCollection<T>(collectionName)
    val docs = receive<List<T>>()
        .mapNotNull { customAction(it) }
        .also { collection.insertMany(it) }
    respond(docs)
}

@PublishedApi
internal inline fun <reified T : Any> httpPostDefaultMultipleItemBehaviour(
    database: MongoDatabase,
    collectionName: String,
    crossinline customAction: DataInterceptor<T>,
) = httpPutDefaultMultipleItemBehaviour(database, collectionName, customAction)

@PublishedApi
internal inline fun <reified T : Any> httpGetDefaultMultipleItemBehaviour(
    database: MongoDatabase,
    collectionName: String,
    crossinline customAction: DataInterceptor<T>,
): CallHandler = {
    val collection = database.getCollection<T>(collectionName)
    val docs = receiveEntityIds().asFlow()
        .map { collection.find(Filters.eq("_id", it)).firstOrNull() }
        .filterNotNull()
        .map { customAction(it) }
        .filterNotNull()
        .toList()
    respond(docs)
}

@PublishedApi
internal inline fun <reified T : Any> httpDeleteDefaultSingleItemBehaviour(
    database: MongoDatabase,
    collectionName: String,
    crossinline customAction: DataInterceptor<T>,
): CallHandler = {
    val collection = database.getCollection<T>(collectionName)
    val doc = collection.find(Filters.eq("_id", documentId)).firstOrNull()?.let { customAction(it) }
    if (doc != null) {
        collection.deleteOne(Filters.eq("_id", documentId))
        respond(doc)
    } else {
        respond(HttpStatusCode.Forbidden)
    }
}

@PublishedApi
internal inline fun <reified T : Any> httpPutDefaultSingleItemBehaviour(
    database: MongoDatabase,
    collectionName: String,
    crossinline customAction: DataInterceptor<T>,
): CallHandler = {
    val collection = database.getCollection<T>(collectionName)
    customAction(receive())?.let {
        if (collection.find(Filters.eq("_id", documentId)).firstOrNull() == null) {
            collection.insertOne(it)
            respond(HttpStatusCode.OK)
        }
    } ?: respond(HttpStatusCode.Forbidden)
}

@PublishedApi
internal inline fun <reified T : Any> httpPostDefaultSingleItemBehaviour(
    database: MongoDatabase,
    collectionName: String,
    crossinline customAction: DataInterceptor<T>,
): CallHandler = {
    val collection = database.getCollection<T>(collectionName)
    customAction(receive())?.also {
        if (collection.find(Filters.eq("_id", documentId)).firstOrNull() == null) {
            collection.insertOne(it)
        } else {
            collection.replaceOne(Filters.eq("_id", documentId), it)
        }
        respond(it)
    } ?: respond(HttpStatusCode.Forbidden)
}

@PublishedApi
internal inline fun <reified T : Any> httpGetDefaultSingleItemBehaviour(
    database: MongoDatabase,
    collectionName: String,
    crossinline customAction: DataInterceptor<T>,
): CallHandler = {
    database.getCollection<T>(collectionName)
        .find(Filters.eq("_id", documentId))
        .firstOrNull()
        ?.let { customAction(it) }
        ?.let { respond(it) }
        ?: respond(HttpStatusCode.NotFound)
}

internal operator fun <K1, K2, V> Map<Pair<K1, K2>, V>.get(key1: K1, key2: K2) =
    get(key1 to key2)

@PublishedApi
internal operator fun <K1, K2, V> MutableMap<Pair<K1, K2>, V>.set(key1: K1, key2: K2, value: V) {
    this[key1 to key2] = value
}

typealias DataInterceptor<K> = suspend ApplicationCall.(K) -> K?

fun <T : Any> Behaviour<T>.dataInterceptor(action: DataInterceptor<T>) {
    dataInterceptor = action
}
