package sdui_frontend.plugins

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.ContentType
import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.request.receive
import io.ktor.server.resources.Resources
import io.ktor.server.resources.get
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonPrimitive
import sdui_frontend.locations.Profile
import sdui_frontend.locations.Type
import sdui_frontend.login.RouteTokenResponse
import sdui_frontend.login.UserLogin
import sdui_frontend.model.BackendError
import sdui_frontend.network.requestAndCatch
import sdui_frontend.ui.component.TopLevelLayout.column
import sdui_frontend.ui.component.TopLevelLayout.lazyColumn
import sdui_frontend.ui.component.TopLevelLayout.row
import sdui_frontend.ui.capability.Capability
import sdui_frontend.ui.capability.CapabilityRequest
import sdui_frontend.ui.component.TopLevelWidget.text
import sdui_frontend.ui.style.FILL
import sdui_frontend.util.WRONG_MAIL
import sdui_frontend.util.WRONG_PASSWORD

fun Application.configureRouting(backendClient: HttpClient) {
    install(Resources)

    routing {
        get("/") {
            call.respondText("Hello World!")
        }
        get<Profile> {
            call.respondText("Location: name=${it.name}, arg1=${it.arg1}, arg2=${it.arg2}")
        }
        get<Type.Edit> {
            call.respondText("Inside $it")
        }
        get<Type.List> {
            call.respondText("Inside $it")
        }

        // These pages should also be authorized: send "Bearer $token" when requesting them.

        route("content") {
            get("a") {
                call.respond(
                    column("abc") {
                        editText("abTuT", "some zzTexttt") { padding(top = 50) }
                        box("", style = {
                            padding(200)
                            color = 0xFF553345
                        }) {
                            text("aa", "AAjjjjjAAAAA")
                            text("aa", "AAAAAkkkkkkkkkkkAA")
                        }
                        editText("abTpuT", "someio Texttt")
                        text("aa", "AAAAAAA")
                        box("bb") {
                            text("ab", "Helooolo!") {
                                color = 0xFFAA66BB
                                padding(40)
                            }
                            text("ba", "Hellppo!")
                        }
                        button("122", "click!!") { click = "333" }
                        button("112", "This should carry over data.") {
                            navigate = "e"
                            keys = listOf("abTpuT")
                        }
                    },
                )
            }

            get("b") {
                call.respond(
                    column("abc", style = { padding(30) }) {
                        text("aa", " --- BBB ---")
                        box("bb") {
                            text("ab", "Helooolo!") {
                                color = 0xFFAA66BB
                                padding(40)
                            }
                            text("ba", "Hellppo!")
                        }
                        button("122", "navigate") { navigate = "c" }
                        divider("kkk")
                        button("122", "click!!") { click = "333" }
                        divider("kkk") { padding(20, 80) }
                        button("112", "click for scrolll!!") { navigate = "d" }
                    },
                )
            }

            get("c") {
                call.respond(
                    lazyColumn("abc") {
                        text("aa", "--- CCC ---")
                        box("bb") {
                            text("ab", "Helooolo!") {
                                color = 0xFFAA66BB
                                padding(40)
                            }
                            text("ba", "Hellppo!")
                        }
                        button("122", "click!!") { click = "333" }
                        box("bb") {
                            text("ab", "Helooolo!") {
                                color = 0xFFAA66BB
                                padding(40)
                            }
                            text("ba", "Hellppo!")
                        }
                        button("122", "click!!") { click = "333" }
                        box("bb") {
                            text("ab", "Helooolo!") {
                                color = 0xFFAA66BB
                                padding(40)
                            }
                            text("ba", "Hellppo!")
                        }
                        button("122", "click!!") { click = "333" }
                        box("bb") {
                            text("ab", "Helooolo!") {
                                color = 0xFFAA66BB
                                padding(40)
                            }
                            text(
                                "ba",
                                "HellpHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppopo!",
                            ) {
                                width = FILL
                                height = 50
                            }
                        }
                        lazyRow("afggefgfe", style = { width = FILL }) {
                            (0..<16).forEach {
                                text("ba", "Hellppo!- $it")
                            }
                        }
                        button("122", "click!!") { click = "333" }
                        button("112", "click for AAa!!") { navigate = "a" }
                    },
                )
            }

            get("d") {
                call.respond(
                    row("dddddd") {
                        lazyColumn("abc", style = { width = FILL }) {
                            (0..<16).forEach {
                                image("ab", "https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg") {
                                    height = 90
                                    width = 160
                                }
                                text("ba", "Image $it")
                            }

                            divider("dfef") {
                                height = 10
                                width = 100
                                padding(12)
                            }

                            lazyRow("afggefgfe", style = {
                                width = FILL
                                padding(45, 0)
                            }) {
                                (0..<21).forEach {
                                    column("ffff") {
                                        text("YEEEE", "ROW ROW")
                                        text("YEEEE", "ROW lelelel ROW") {
                                            color = if (it % 2 == 0) 0xFF662234 else 0xFF887744
                                        }
                                        text("YEEEE", "rowItem $it")
                                    }
                                }
                            }

                            editText("abTT", "https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
                            text("ba", "Helltthppo!")
                        }

                        text("eeee", "You can scroll me down :D") {
                            padding(start = 25)
                            color = 0xFF223344
                        }
                        text("eeee", "lelelel") { color = 0xFFFF0000 }
                    },
                )
            }

            get("capabilities") {
                call.respond(
                    column("capabilities") {
                        text("intro", "Request a hardware capability from this client:")
                        Capability.entries.forEach { capability ->
                            button("request-${capability.name.lowercase()}", capability.name) {
                                requestCapability(
                                    CapabilityRequest(
                                        id = capability.name.lowercase(),
                                        capability = capability,
                                        resultKey = "capability-${capability.name.lowercase()}",
                                    ),
                                )
                            }
                        }
                    },
                )
            }

            get("e") {
                val data = call.receive<Map<String, JsonElement>>()
                call.respond(text("deee", data.getValue("abTpuT").jsonPrimitive.content))
            }
        }

        post("/capability-result") {
            val result = call.receive<Map<String, JsonElement>>()
            call.respond(text("capability-result", result.toString()))
        }

        route("auth") {
            post("login") {
                val user = call.receive<UserLogin>()

                backendClient.requestAndCatch(
                    block = {
                        val response = post("auth/login") {
                            contentType(ContentType.Application.Json)
                            setBody(user)
                        }
                        val token = response.body<Map<String, String>>()["token"]
                            ?: error("Backend did not return a token")
                        // TODO validity should come from the server
                        call.respond(RouteTokenResponse(token, 50000, listOf("a", "b", "c", "d", "e")))
                    },
                    errorHandler = {
                        when (response.status) {
                            HttpStatusCode.BadRequest -> call.respond(BackendError(WRONG_MAIL, response.bodyAsText()))
                            HttpStatusCode.Unauthorized -> call.respond(BackendError(WRONG_PASSWORD, response.bodyAsText()))
                            else -> throw this
                        }
                    },
                )
            }
        }

        post("/click{id}") {
            when (val id = call.parameters["id"]) {
                "122" -> {
                    call.respond(
                        column("abc") {
                            editText("abTuT", "some Texttt")
                            image("ab", "https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
                            text("ba", "Helltthppo!") { padding(25, 77) }
                            text("1111", "Umbertoooo") { padding(24, 56) }
                            editText("abTuT", "some Texttt")
                            button("666", "-- click after entering text") { click = "333" }
                            column("1122") {
                                text("1123", "Helllo")
                                text("1233", "afasgrg")
                            }
                            button("777", "get data from DB") { click = "333" }
                        },
                    )
                }

                "666" -> {
                    val enteredText = call.receive<Map<String, String>>()["abTuT"].orEmpty()
                    call.respond(
                        column("a6bc") {
                            image("6ab", "https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
                            text("6pba", "Helltthppo!")
                            text("11116", enteredText)
                        },
                    )
                }

                "777" -> {
                    val enteredText = call.receive<Map<String, String>>()["abTuT"].orEmpty()
                    call.respond(
                        column("a6bc") {
                            image("6ab", "https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
                            text("6pba", "DATA FROM DB --- Helltthppo!")
                            text("11116", enteredText)
                        },
                    )
                }

                "112" -> {
                    call.respond(
                        lazyColumn("abc") {
                            repeat(10) {
                                image("ab", "https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
                            }
                            editText("abTT", "https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
                            text("ba", "Helltthppo!")
                        },
                    )
                }

                else -> call.respond(HttpStatusCode.NotFound, "Unknown click action $id")
            }
        }
    }
}
