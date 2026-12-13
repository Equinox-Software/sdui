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
import kotlinx.serialization.json.jsonPrimitive
import sdui_frontend.demo.DemoShop
import sdui_frontend.demo.DemoWarehouse
import sdui_frontend.i18n.Messages
import sdui_frontend.i18n.language
import sdui_frontend.locations.Profile
import sdui_frontend.locations.Type
import sdui_frontend.login.RouteTokenResponse
import sdui_frontend.login.UserLogin
import sdui_frontend.model.BackendError
import sdui_frontend.network.requestAndCatch
import sdui_frontend.pages.capabilitiesPage
import sdui_frontend.pages.pageA
import sdui_frontend.pages.pageB
import sdui_frontend.pages.pageC
import sdui_frontend.pages.pageCapabilities
import sdui_frontend.pages.pageClick112
import sdui_frontend.pages.pageClick122
import sdui_frontend.pages.pageD
import sdui_frontend.pages.pageImages
import sdui_frontend.pages.pageIndex
import sdui_frontend.pages.cartPage
import sdui_frontend.pages.checkoutPage
import sdui_frontend.pages.imagesPage
import sdui_frontend.pages.indexPage
import sdui_frontend.pages.orderPage
import sdui_frontend.pages.pageData
import sdui_frontend.pages.palletPage
import sdui_frontend.pages.receivePage
import sdui_frontend.pages.respondCached
import sdui_frontend.pages.shopPage
import sdui_frontend.pages.storagePage
import sdui_frontend.pages.warehousePage
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.Text
import sdui_frontend.util.WRONG_MAIL
import sdui_frontend.util.WRONG_PASSWORD

fun Application.configureRouting(backendClient: HttpClient) {
    install(Resources)

    val shop = DemoShop()
    val warehouse = DemoWarehouse()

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
            get("index") { call.respondCached(pageIndex.forLanguage(call.language())) }
            get("a") { call.respondCached(pageA) }
            get("b") { call.respondCached(pageB) }
            get("c") { call.respondCached(pageC) }
            get("d") { call.respondCached(pageD) }
            get("images") { call.respondCached(pageImages.forLanguage(call.language())) }
            get("capabilities") { call.respondCached(pageCapabilities.forLanguage(call.language())) }

            get("e") {
                val data = call.pageData()
                call.respond(Text(data["abTpuT"]?.jsonPrimitive?.content.orEmpty()))
            }

            route("shop") {
                get { call.respond(shopPage(call.messages(), shop)) }

                get("cart") {
                    val data = call.pageData()
                    data["add"]?.jsonPrimitive?.content?.let(shop::add)
                    data["remove"]?.jsonPrimitive?.content?.let(shop::remove)
                    call.respond(cartPage(call.messages(), shop))
                }

                get("checkout") { call.respond(checkoutPage(call.messages(), shop)) }

                get("order") {
                    val payment = call.pageData()["payment"]?.jsonPrimitive?.content ?: "on-delivery"
                    call.respond(orderPage(call.messages(), shop, payment))
                }
            }

            route("warehouse") {
                get { call.respond(warehousePage(call.messages(), warehouse)) }

                get("receive") { call.respond(receivePage(call.messages())) }

                get("pallet") {
                    val data = call.pageData()
                    call.respond(
                        palletPage(
                            messages = call.messages(),
                            warehouse = warehouse,
                            sku = data["sku"]?.jsonPrimitive?.content,
                            quantity = data["quantity"]?.jsonPrimitive?.content?.toIntOrNull(),
                        ),
                    )
                }

                get("storage") {
                    val data = call.pageData()
                    call.respond(
                        storagePage(
                            messages = call.messages(),
                            warehouse = warehouse,
                            palletId = data["pallet"]?.jsonPrimitive?.content,
                            stellplatz = data["stellplatz"]?.jsonPrimitive?.content,
                        ),
                    )
                }
            }
        }

        post("/capability-result") {
            val result = call.pageData()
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
                        call.respond(RouteTokenResponse(token, 50000, listOf("index", "a", "b", "c", "d", "e")))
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
                "122" -> call.respondCached(pageClick122)
                "112" -> call.respondCached(pageClick112)

                "666" -> {
                    val enteredText = call.pageData()["abTuT"]?.jsonPrimitive?.content.orEmpty()
                    call.respond(
                        Column {
                            Image("https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
                            Text("Helltthppo!")
                            Text(enteredText)
                        },
                    )
                }

                "777" -> {
                    val enteredText = call.pageData()["abTuT"]?.jsonPrimitive?.content.orEmpty()
                    call.respond(
                        Column {
                            Image("https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
                            Text("DATA FROM DB --- Helltthppo!")
                            Text(enteredText)
                        },
                    )
                }

                else -> call.respond(HttpStatusCode.NotFound, "Unknown click action $id")
            }
        }
    }
}

private fun io.ktor.server.application.ApplicationCall.messages(): Messages =
    Messages.forLanguage(language())
