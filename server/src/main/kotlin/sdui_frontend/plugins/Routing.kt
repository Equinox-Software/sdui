package sdui_frontend.plugins

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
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
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonPrimitive
import sdui_frontend.locations.Profile
import sdui_frontend.locations.Type
import sdui_frontend.login.RouteTokenResponse
import sdui_frontend.login.UserLogin
import sdui_frontend.model.BackendError
import sdui_frontend.network.requestAndCatch
import sdui_frontend.ui.capability.Capability
import sdui_frontend.ui.dsl.Box
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.LazyColumn
import sdui_frontend.ui.dsl.LazyRow
import sdui_frontend.ui.dsl.Modifier
import sdui_frontend.ui.dsl.Row
import sdui_frontend.ui.dsl.Text
import sdui_frontend.ui.dsl.carry
import sdui_frontend.ui.dsl.navigate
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
                    Column {
                        TextField("abTuT", "some zzTexttt", Modifier.padding(top = 50))
                        Box(Modifier.padding(200).color(0xFF553345)) {
                            Text("AAjjjjjAAAAA")
                            Text("AAAAAkkkkkkkkkkkAA")
                        }
                        TextField("abTpuT", "someio Texttt")
                        Text("AAAAAAA")
                        Box(Modifier.padding(40).color(0xFFAA66BB)) {
                            Text("Helooolo!")
                            Text("Hellppo!")
                        }
                        Button("click!!") { click("333") }
                        Button("This should carry over data.") {
                            carry("abTpuT")
                            navigate("e")
                        }
                    },
                )
            }

            get("b") {
                call.respond(
                    Column(Modifier.padding(30)) {
                        Text(" --- BBB ---")
                        Box {
                            Text("Helooolo!", Modifier.padding(40).color(0xFFAA66BB))
                            Text("Hellppo!")
                        }
                        Button("navigate") { navigate("c") }
                        Divider()
                        Button("click!!") { click("333") }
                        Divider(Modifier.padding(20, 80))
                        Button("click for scrolll!!") { navigate("d") }
                    },
                )
            }

            get("c") {
                call.respond(
                    LazyColumn {
                        Text("--- CCC ---")
                        Box {
                            Text("Helooolo!", Modifier.padding(40).color(0xFFAA66BB))
                            Text("Hellppo!")
                        }
                        Button("click!!") { click("333") }
                        Box {
                            Text("Helooolo!", Modifier.padding(40).color(0xFFAA66BB))
                            Text("Hellppo!")
                        }
                        Button("click!!") { click("333") }
                        Box {
                            Text("Helooolo!", Modifier.padding(40).color(0xFFAA66BB))
                            Text("Hellppo!")
                        }
                        Button("click!!") { click("333") }
                        Box {
                            Text("Helooolo!", Modifier.padding(40).color(0xFFAA66BB))
                            Text(
                                "HellpHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppoHellppopo!",
                                Modifier.fillMaxWidth().height(50),
                            )
                        }
                        LazyRow(Modifier.fillMaxWidth()) {
                            items(0..<16) { index ->
                                Text("Hellppo!- $index")
                            }
                        }
                        Button("click!!") { click("333") }
                        Button("click for AAa!!") { navigate("a") }
                    },
                )
            }

            get("d") {
                call.respond(
                    Row {
                        LazyColumn(Modifier.fillMaxWidth()) {
                            items(0..<16) { index ->
                                Image("https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg", Modifier.height(90).width(160))
                                Text("Image $index")
                            }

                            Divider(Modifier.height(10).width(100).padding(12))

                            LazyRow(Modifier.fillMaxWidth().padding(45, 0)) {
                                items(0..<21) { index ->
                                    Column {
                                        Text("ROW ROW")
                                        Text(
                                            "ROW lelelel ROW",
                                            Modifier.color(if (index % 2 == 0) 0xFF662234 else 0xFF887744),
                                        )
                                        Text("rowItem $index")
                                    }
                                }
                            }

                            TextField("abTT", "https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
                            Text("Helltthppo!")
                        }

                        Text("You can scroll me down :D", Modifier.padding(start = 25).color(0xFF223344))
                        Text("lelelel", Modifier.color(0xFFFF0000))
                    },
                )
            }

            get("capabilities") {
                call.respond(
                    Column {
                        Text("Request a hardware capability from this client:")
                        Capability.entries.forEach { capability ->
                            CapabilityButton(capability)
                        }
                    },
                )
            }

            get("e") {
                val data = call.receive<Map<String, JsonElement>>()
                call.respond(Text(data.getValue("abTpuT").jsonPrimitive.content))
            }
        }

        post("/capability-result") {
            val result = call.receive<Map<String, JsonElement>>()
            call.respond(Column { Text(result.toString()) })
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
                        Column {
                            TextField("abTuT", "some Texttt")
                            Image("https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
                            Text("Helltthppo!", Modifier.padding(25, 77))
                            Text("Umbertoooo", Modifier.padding(24, 56))
                            TextField("abTuT", "some Texttt")
                            Button("-- click after entering text") { click("333") }
                            Column {
                                Text("Helllo")
                                Text("afasgrg")
                            }
                            Button("get data from DB") { click("333") }
                        },
                    )
                }

                "666" -> {
                    val enteredText = call.receive<Map<String, String>>()["abTuT"].orEmpty()
                    call.respond(
                        Column {
                            Image("https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
                            Text("Helltthppo!")
                            Text(enteredText)
                        },
                    )
                }

                "777" -> {
                    val enteredText = call.receive<Map<String, String>>()["abTuT"].orEmpty()
                    call.respond(
                        Column {
                            Image("https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
                            Text("DATA FROM DB --- Helltthppo!")
                            Text(enteredText)
                        },
                    )
                }

                "112" -> {
                    call.respond(
                        LazyColumn {
                            items(0..<10) {
                                Image("https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
                            }
                            TextField("abTT", "https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
                            Text("Helltthppo!")
                        },
                    )
                }

                else -> call.respond(HttpStatusCode.NotFound, "Unknown click action $id")
            }
        }
    }
}
