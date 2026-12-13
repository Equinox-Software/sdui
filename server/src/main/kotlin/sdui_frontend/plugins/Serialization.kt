package sdui_frontend.plugins

import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import kotlinx.serialization.json.Json

/** Shared JSON format: same settings for negotiated and cached/pre-serialized responses. */
val pageJson = Json {
    prettyPrint = System.getenv("SDUI_PRETTY_JSON") == "true"
    ignoreUnknownKeys = true
    encodeDefaults = true
}

fun Application.configureSerialization() {
    install(ContentNegotiation) {
        json(pageJson)
    }
}
