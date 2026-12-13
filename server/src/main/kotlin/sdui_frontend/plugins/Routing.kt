package sdui_frontend.plugins

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.resources.Resources
import io.ktor.server.sse.SSE
import io.ktor.server.sse.sse
import io.ktor.sse.ServerSentEvent
import sdui_frontend.domain.WarehouseEvent
import io.ktor.server.resources.get
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import sdui_frontend.i18n.Messages
import sdui_frontend.i18n.language
import sdui_frontend.locations.Profile
import sdui_frontend.locations.Type
import sdui_frontend.login.RouteTokenResponse
import sdui_frontend.login.UserLogin
import sdui_frontend.model.BackendError
import sdui_frontend.network.requestAndCatch
import sdui_frontend.security.AUTH_JWT
import sdui_frontend.security.AuthService
import sdui_frontend.security.LoginResult
import sdui_frontend.pages.appsFor
import sdui_frontend.backend.BackendApi
import sdui_frontend.pages.capabilitiesPage
import sdui_frontend.pages.deliveryPage
import sdui_frontend.pages.inhousePage
import sdui_frontend.pages.posPage
import sdui_frontend.pages.pageA
import sdui_frontend.pages.pageB
import sdui_frontend.pages.pageC
import sdui_frontend.pages.pageCapabilities
import sdui_frontend.pages.pageContract
import sdui_frontend.pages.pageGallery
import sdui_frontend.pages.pageClick112
import sdui_frontend.pages.pageClick122
import sdui_frontend.pages.pageD
import sdui_frontend.pages.pageImages
import sdui_frontend.pages.cartPage
import sdui_frontend.pages.checkoutPage
import sdui_frontend.pages.imagesPage
import sdui_frontend.pages.indexPage
import sdui_frontend.pages.notificationsPage
import sdui_frontend.pages.routesFor
import sdui_frontend.theme.ThemeConfig
import sdui_frontend.pdf.ContractPdf
import sdui_frontend.domain.SignatureData
import sdui_frontend.pages.orderPage
import sdui_frontend.pages.pageData
import sdui_frontend.pages.palletPage
import sdui_frontend.pages.receivePage
import sdui_frontend.pages.respondCached
import sdui_frontend.pages.storagePage
import sdui_frontend.pages.warehousePage
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.Text
import sdui_frontend.util.WRONG_MAIL
import sdui_frontend.util.WRONG_PASSWORD


/**
 * Content pages run on every client: native clients may send GET (with a body),
 * but browsers forbid bodies on GET, so the web client must POST instead.
 * Register both so page loads (which carry action data like "add"/"claim") work everywhere.
 */
private fun Route.getOrPost(path: String, handler: suspend RoutingContext.() -> Unit) {
    get(path, handler)
    post(path, handler)
}

private fun Route.getOrPost(handler: suspend RoutingContext.() -> Unit) {
    get(handler)
    post(handler)
}

fun Application.configureRouting(
    backendClient: HttpClient,
    backendHost: String?,
    authService: AuthService,
    backendApi: BackendApi,
    theme: ThemeConfig,
) {
    install(Resources)
    install(SSE)
    installVersionCheck()

    val runtime = ServerRuntime()

    routing {
        get("/") {
            call.respondText("Hello World!")
        }
        get("/version") {
            call.respond(ServerVersion(SduiVersion.SERVER, SduiVersion.API, SduiVersion.MIN_CLIENT_API))
        }
        get("/theme") {
            call.respond(theme)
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

        authenticate(AUTH_JWT, optional = true) {
        route("content") {
            getOrPost("index") {
                val roles = call.roles()
                call.respond(
                    indexPage(
                        messages = call.messages(),
                        apps = appsFor(roles),
                        username = call.username(),
                        info = runtime.info(demoData = backendHost == null),
                    ),
                )
            }
            getOrPost("a") { call.respondCached(pageA) }
            getOrPost("b") { call.respondCached(pageB) }
            getOrPost("c") { call.respondCached(pageC) }
            getOrPost("d") { call.respondCached(pageD) }
            getOrPost("images") { call.respondCached(pageImages.forLanguage(call.language())) }
            getOrPost("capabilities") { call.respondCached(pageCapabilities.forLanguage(call.language())) }
            getOrPost("contract") { call.respondCached(pageContract.forLanguage(call.language())) }
            getOrPost("gallery") { call.respondCached(pageGallery.forLanguage(call.language())) }
            getOrPost("notifications") {
                call.respond(
                    notificationsPage(
                        messages = call.messages(),
                        notifications = backendApi.notifications(call.username().orEmpty()),
                    ),
                )
            }
            getOrPost("notifications/clear") {
                backendApi.clearNotifications(call.username().orEmpty())
                call.respond(
                    notificationsPage(
                        messages = call.messages(),
                        notifications = backendApi.notifications(call.username().orEmpty()),
                    ),
                )
            }

            post("contract/pdf") {
                val data = call.pageData()
                val name = data["name"]?.jsonPrimitive?.content?.trim()?.take(100).orEmpty().ifBlank { "Customer" }
                val signature = SignatureData.parseOrNull(data["signature"]?.jsonPrimitive?.content)
                val messages = call.messages()
                val pdf = ContractPdf.create(
                    title = messages["contract.title"],
                    paragraphs = listOf(messages["contract.text"]),
                    signer = name,
                    signature = signature,
                )
                call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=\"contract.pdf\"")
                call.respondBytes(pdf, ContentType.Application.Pdf)
            }

            getOrPost("e") {
                val data = call.pageData()
                call.respond(Text(data["abTpuT"]?.jsonPrimitive?.content.orEmpty()))
            }

            route("pos") {
                getOrPost { call.respond(posPage(call.messages(), backendApi)) }

                getOrPost("cart") {
                    val data = call.pageData()
                    call.respond(
                        cartPage(
                            messages = call.messages(),
                            api = backendApi,
                            add = data["add"]?.jsonPrimitive?.content,
                            remove = data["remove"]?.jsonPrimitive?.content,
                        ),
                    )
                }

                getOrPost("checkout") { call.respond(checkoutPage(call.messages(), backendApi)) }

                getOrPost("order") {
                    val payment = call.pageData()["payment"]?.jsonPrimitive?.content ?: "on-delivery"
                    call.respond(orderPage(call.messages(), backendApi, payment))
                }
            }

            route("delivery") {
                getOrPost {
                    call.pageData()["advance"]?.jsonPrimitive?.content?.let { backendApi.advanceDelivery(it) }
                    call.respond(deliveryPage(call.messages(), backendApi))
                }
            }

            route("inhouse") {
                getOrPost {
                    call.pageData()["done"]?.jsonPrimitive?.content?.let { backendApi.completeTask(it) }
                    call.respond(inhousePage(call.messages(), backendApi))
                }
            }

            route("warehouse") {
                getOrPost {
                    val data = call.pageData()
                    val warehouse = data["warehouse"]?.jsonPrimitive?.content
                        ?: backendApi.warehouseNames().first()
                    val username = call.username() ?: "demo"
                    data["create"]?.let { backendApi.createPicking(warehouse) }
                    data["claim"]?.jsonPrimitive?.content?.let { backendApi.claimPicking(it, username) }
                    val notice = data["complete"]?.jsonPrimitive?.content?.let { id ->
                        backendApi.completePicking(id, data["scan"]?.jsonPrimitive?.content.orEmpty())
                            .fold(onSuccess = { "Order ${it.id} done" }, onFailure = { it.message })
                    }
                    call.respond(warehousePage(call.messages(), backendApi, warehouse, username, notice))
                }

                getOrPost("receive") { call.respond(receivePage(call.messages())) }

                getOrPost("pallet") {
                    val data = call.pageData()
                    call.respond(
                        palletPage(
                            messages = call.messages(),
                            api = backendApi,
                            sku = data["sku"]?.jsonPrimitive?.content,
                            quantity = data["quantity"]?.jsonPrimitive?.content?.toIntOrNull(),
                        ),
                    )
                }

                getOrPost("storage") {
                    val data = call.pageData()
                    call.respond(
                        storagePage(
                            messages = call.messages(),
                            api = backendApi,
                            palletId = data["pallet"]?.jsonPrimitive?.content,
                            stellplatz = data["stellplatz"]?.jsonPrimitive?.content,
                        ),
                    )
                }
            }
        }
        }

        sse("/events/notifications") {
            val user = call.request.queryParameters["user"].orEmpty()
            backendApi.notificationEvents(user).collect { notification ->
                send(
                    ServerSentEvent(
                        data = pageJson.encodeToString(sdui_frontend.domain.Notification.serializer(), notification),
                        event = "notification",
                    ),
                )
            }
        }

        sse("/events/warehouse") {
            val warehouse = call.request.queryParameters["warehouse"] ?: "WH-1"
            backendApi.warehouseEvents(warehouse).collect { event ->
                send(ServerSentEvent(data = pageJson.encodeToString(WarehouseEvent.serializer(), event), event = "warehouse"))
            }
        }

        post("/capability-result") {
            val result = call.pageData()
            call.respond(Column { Text(result.toString()) })
        }

        route("auth") {
            post("login") {
                val user = call.receive<UserLogin>()
                if (backendHost == null) {
                    // Self-contained deployment (e.g. Vercel): authenticate against the mock users.
                    when (val result = authService.login(user.username, user.password)) {
                        is LoginResult.Success -> call.respond(
                            RouteTokenResponse(result.token, result.validUntil, routesFor(result.roles)),
                        )
                        LoginResult.WrongPassword -> call.respond(
                            HttpStatusCode.Unauthorized,
                            BackendError(HttpStatusCode.Unauthorized, "Incorrect Password."),
                        )
                        LoginResult.UnknownUser -> call.respond(
                            HttpStatusCode.BadRequest,
                            BackendError(HttpStatusCode.BadRequest, "No user ${user.username} exists."),
                        )
                    }
                } else {
                    backendClient.requestAndCatch(
                        block = {
                            val response = post("auth/login") {
                                contentType(ContentType.Application.Json)
                                setBody(user)
                            }
                            val payload = response.body<Map<String, JsonElement>>()
                            val token = payload["token"]?.jsonPrimitive?.content
                                ?: error("Backend did not return a token")
                            val roles = payload["roles"]?.jsonArray?.map { it.jsonPrimitive.content }?.toSet()
                                ?: setOf("user")
                            // Token validity comes from the backend; older backends that
                            // do not send it get a one-hour local assumption.
                            val validUntil = payload["validUntil"]?.jsonPrimitive?.longOrNull
                                ?: (System.currentTimeMillis() + 3_600_000L)
                            call.respond(RouteTokenResponse(token, validUntil, routesFor(roles)))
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

private fun ApplicationCall.messages(): Messages = Messages.forLanguage(language())

private fun ApplicationCall.roles(): Set<String> =
    principal<JWTPrincipal>()?.payload?.getClaim("roles")?.asList(String::class.java)?.toSet()
        ?: setOf("user")

private fun ApplicationCall.username(): String? =
    principal<JWTPrincipal>()?.payload?.getClaim("username")?.asString()
