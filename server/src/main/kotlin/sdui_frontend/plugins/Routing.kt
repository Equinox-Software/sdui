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
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.path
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
import sdui_frontend.pages.ALL_MODULES
import sdui_frontend.pages.appsFor
import sdui_frontend.pages.moduleForContentPath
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
import sdui_frontend.pages.agreementsPage
import sdui_frontend.pages.customerDetailPage
import sdui_frontend.pages.customersPage
import sdui_frontend.pages.deliveryDetailPage
import sdui_frontend.pages.inventoryItemPage
import sdui_frontend.pages.inventoryPage
import sdui_frontend.pages.invoiceDetailPage
import sdui_frontend.pages.productDetailPage
import sdui_frontend.pages.productionPage
import sdui_frontend.pages.purchaseOrderDetailPage
import sdui_frontend.pages.purchasingPage
import sdui_frontend.pages.revenuePage
import sdui_frontend.pages.serviceDetailPage
import sdui_frontend.pages.servicePage
import sdui_frontend.pages.workOrderDetailPage
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.Text
import sdui_frontend.ui.viewport.ViewportBucket
import sdui_frontend.util.WRONG_MAIL
import sdui_frontend.util.WRONG_PASSWORD


fun Application.configureRouting(
    backendClient: HttpClient,
    backendHost: String?,
    authService: AuthService,
    backendApi: BackendApi,
    theme: ThemeConfig,
    /** Demo/test only: let callers without a token use every module. */
    allowAnonymousModules: Boolean = false,
) {
    install(Resources)
    install(SSE)
    installVersionCheck()

    val runtime = ServerRuntime()

    routing {
        /**
         * Content pages run on every client: native clients may send GET (with a
         * body), browsers forbid bodies on GET, so the web client uses POST.
         * Every content handler goes through here, which also enforces module
         * licenses from the signed JWT claim before any page data is produced.
         * Hiding a tile in the UI is cosmetic - this is the real gate.
         */
        fun Route.guarded(path: String?, handler: suspend RoutingContext.() -> Unit) {
            val wrapped: suspend RoutingContext.() -> Unit = {
                val module = moduleForContentPath(call.request.path())
                if (module != null && module !in call.callerModules(allowAnonymousModules)) {
                    call.respond(
                        HttpStatusCode.Forbidden,
                        BackendError(
                            HttpStatusCode.Forbidden.value,
                            "Your plan doesn't include this module. Contact your administrator to unlock it.",
                        ),
                    )
                } else {
                    handler()
                }
            }
            if (path == null) {
                get(wrapped)
                post(wrapped)
            } else {
                get(path, wrapped)
                post(path, wrapped)
            }
        }

        // Local helpers so every content route below is guarded without repeating it.
        fun Route.getOrPost(path: String, handler: suspend RoutingContext.() -> Unit) = guarded(path, handler)
        fun Route.getOrPost(handler: suspend RoutingContext.() -> Unit) = guarded(null, handler)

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
                val licenses = call.callerModules(allowAnonymousModules)
                call.respond(
                    indexPage(
                        messages = call.messages(),
                        apps = appsFor(roles, licenses),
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
            getOrPost("contract/list") { call.respond(agreementsPage(call.messages(), backendApi)) }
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
                getOrPost {
                    val room = call.pageData()["room"]?.jsonPrimitive?.content
                    call.respond(posPage(call.messages(), backendApi, room = room))
                }

                getOrPost("product") {
                    val id = call.pageData()["id"]?.jsonPrimitive?.content
                    call.respond(productDetailPage(call.messages(), backendApi, id))
                }

                getOrPost("cart") {
                    val data = call.pageData()
                    call.respond(
                        cartPage(
                            messages = call.messages(),
                            api = backendApi,
                            add = data["add"]?.jsonPrimitive?.content,
                            remove = data["remove"]?.jsonPrimitive?.content,
                            qty = data["qty"]?.jsonPrimitive?.content?.toDoubleOrNull()?.toInt() ?: 1,
                            variant = data["finish"]?.jsonPrimitive?.content,
                            discountCode = data["discount-code"]?.jsonPrimitive?.content,
                        ),
                    )
                }

                getOrPost("checkout") {
                    val data = call.pageData()
                    call.respond(
                        checkoutPage(
                            messages = call.messages(),
                            api = backendApi,
                            payment = data["payment"]?.jsonPrimitive?.content ?: "on-delivery",
                            customerId = data["customer"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() },
                        ),
                    )
                }

                getOrPost("order") {
                    val data = call.pageData()
                    val payment = data["payment"]?.jsonPrimitive?.content ?: "on-delivery"
                    call.respond(
                        orderPage(
                            messages = call.messages(),
                            api = backendApi,
                            payment = payment,
                            customerId = data["customer"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() },
                            given = data["given"]?.jsonPrimitive?.content,
                        ),
                    )
                }
            }

            route("delivery") {
                getOrPost {
                    call.pageData()["advance"]?.jsonPrimitive?.content?.let { backendApi.advanceDelivery(it) }
                    call.respond(deliveryPage(call.messages(), backendApi))
                }

                getOrPost("detail") {
                    val data = call.pageData()
                    val id = data["id"]?.jsonPrimitive?.content
                    if (data["advance"] != null && id != null) backendApi.advanceDelivery(id)
                    if (data["issue"] != null && id != null) {
                        backendApi.reportDeliveryIssue(id, data["delivery-issue"]?.jsonPrimitive?.content.orEmpty())
                    }
                    call.respond(deliveryDetailPage(call.messages(), backendApi, id, viewport = call.viewport()))
                }
            }

            route("inhouse") {
                getOrPost {
                    val data = call.pageData()
                    data["done"]?.jsonPrimitive?.content?.let { backendApi.completeTask(it) }
                    if (data["add"] != null) {
                        backendApi.addTask(
                            title = data["task-title"]?.jsonPrimitive?.content.orEmpty(),
                            assignee = data["task-assignee"]?.jsonPrimitive?.content,
                            dueLabel = data["task-due"]?.jsonPrimitive?.content.orEmpty(),
                        )
                    }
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

            // --- Revenue ---

            route("revenue") {
                getOrPost {
                    val status = call.pageData()["status"]?.jsonPrimitive?.content
                    call.respond(revenuePage(call.messages(), backendApi, statusFilter = status))
                }

                getOrPost("invoice") {
                    val data = call.pageData()
                    val id = data["id"]?.jsonPrimitive?.content
                    if (data["pay"] != null && id != null) backendApi.recordPayment(id)
                    if (data["remind"] != null && id != null) backendApi.sendReminder(id)
                    call.respond(invoiceDetailPage(call.messages(), backendApi, id))
                }

                getOrPost("export") {
                    val csv = backendApi.exportInvoicesCsv()
                    call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=\"invoices.csv\"")
                    call.respondText(csv, ContentType.parse("text/csv"))
                }
            }

            // --- Inventory ---

            route("inventory") {
                getOrPost {
                    val data = call.pageData()
                    call.respond(
                        inventoryPage(
                            messages = call.messages(),
                            api = backendApi,
                            query = data["inv-query"]?.jsonPrimitive?.content ?: data["q"]?.jsonPrimitive?.content,
                            lowOnly = data["low"]?.jsonPrimitive?.content == "1",
                        ),
                    )
                }

                getOrPost("item") {
                    val data = call.pageData()
                    val sku = data["sku"]?.jsonPrimitive?.content
                    if (sku != null) {
                        if (data["reserve"] != null) backendApi.reserveStock(sku, 1, release = false)
                        if (data["release"] != null) backendApi.reserveStock(sku, 1, release = true)
                        if (data["adjust"] != null) {
                            val delta = data["adj-delta"]?.jsonPrimitive?.content
                                ?.toDoubleOrNull()?.toInt() ?: 0
                            backendApi.adjustStock(sku, delta, data["adj-reason"]?.jsonPrimitive?.content.orEmpty())
                        }
                        if (data["transfer"] != null) {
                            val from = backendApi.inventoryItem(sku)?.warehouse ?: "WH-1"
                            backendApi.transferStock(
                                sku = sku,
                                toWarehouse = data["transfer-to"]?.jsonPrimitive?.content ?: from,
                                quantity = data["transfer-qty"]?.jsonPrimitive?.content?.toDoubleOrNull()?.toInt() ?: 1,
                                fromWarehouse = from,
                            )
                        }
                    }
                    call.respond(inventoryItemPage(call.messages(), backendApi, sku))
                }
            }

            // --- Customers ---

            route("customers") {
                getOrPost {
                    val data = call.pageData()
                    val select = data["select"]?.jsonPrimitive?.content == "1"
                    val returnTo = data["returnTo"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                    if (data["create"] != null) {
                        val created = backendApi.createCustomer(
                            name = data["new-name"]?.jsonPrimitive?.content.orEmpty(),
                            email = data["new-email"]?.jsonPrimitive?.content.orEmpty(),
                            phone = data["new-phone"]?.jsonPrimitive?.content.orEmpty(),
                            address = data["new-address"]?.jsonPrimitive?.content.orEmpty(),
                            city = data["new-city"]?.jsonPrimitive?.content.orEmpty(),
                        )
                        if (select) {
                            call.respond(
                                checkoutPage(
                                    messages = call.messages(),
                                    api = backendApi,
                                    payment = data["payment"]?.jsonPrimitive?.content ?: "on-delivery",
                                    customerId = created.id,
                                ),
                            )
                            return@getOrPost
                        }
                    }
                    call.respond(
                        customersPage(
                            messages = call.messages(),
                            api = backendApi,
                            query = data["customer-query"]?.jsonPrimitive?.content ?: data["q"]?.jsonPrimitive?.content,
                            select = select,
                            returnTo = returnTo,
                        ),
                    )
                }

                getOrPost("detail") {
                    val data = call.pageData()
                    val id = data["id"]?.jsonPrimitive?.content
                    if (id != null && data["save"] != null) {
                        backendApi.updateCustomer(
                            id = id,
                            email = data["cust-email"]?.jsonPrimitive?.content.orEmpty(),
                            phone = data["cust-phone"]?.jsonPrimitive?.content.orEmpty(),
                            address = data["cust-address"]?.jsonPrimitive?.content.orEmpty(),
                            city = data["cust-city"]?.jsonPrimitive?.content.orEmpty(),
                        )
                    }
                    if (id != null && data["addNote"] != null) {
                        backendApi.addCustomerNote(id, data["cust-note"]?.jsonPrimitive?.content.orEmpty())
                    }
                    call.respond(customerDetailPage(call.messages(), backendApi, id))
                }
            }

            // --- Production ---

            route("production") {
                getOrPost { call.respond(productionPage(call.messages(), backendApi)) }

                getOrPost("detail") {
                    val data = call.pageData()
                    val id = data["id"]?.jsonPrimitive?.content
                    if (id != null && data["advance"] != null) backendApi.advanceWorkOrder(id)
                    if (id != null && data["assign"] != null) {
                        backendApi.assignWorkOrder(id, data["wo-assignee"]?.jsonPrimitive?.content.orEmpty())
                    }
                    if (id != null && data["issue"] != null) {
                        backendApi.reportWorkOrderIssue(id, data["wo-issue"]?.jsonPrimitive?.content.orEmpty())
                    }
                    call.respond(workOrderDetailPage(call.messages(), backendApi, id))
                }
            }

            // --- Purchasing ---

            route("purchasing") {
                getOrPost { call.respond(purchasingPage(call.messages(), backendApi)) }

                getOrPost("detail") {
                    val data = call.pageData()
                    val id = data["id"]?.jsonPrimitive?.content
                    if (id != null && data["receive"] != null) {
                        val qty = data["receive-qty"]?.jsonPrimitive?.content?.toDoubleOrNull()?.toInt() ?: 1
                        backendApi.receivePurchaseOrder(id, qty)
                    }
                    call.respond(purchaseOrderDetailPage(call.messages(), backendApi, id))
                }
            }

            // --- Service & repairs ---

            route("service") {
                getOrPost { call.respond(servicePage(call.messages(), backendApi)) }

                getOrPost("detail") {
                    val data = call.pageData()
                    val id = data["id"]?.jsonPrimitive?.content
                    if (id != null && data["schedule"] != null) {
                        backendApi.scheduleService(
                            id = id,
                            dateLabel = data["svc-date"]?.jsonPrimitive?.content.orEmpty(),
                            technician = data["svc-tech"]?.jsonPrimitive?.content.orEmpty(),
                        )
                    }
                    if (id != null && data["start"] != null) backendApi.startService(id)
                    if (id != null && data["complete"] != null) backendApi.completeService(id)
                    call.respond(serviceDetailPage(call.messages(), backendApi, id))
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
                            RouteTokenResponse(
                                result.token,
                                result.validUntil,
                                routesFor(result.roles, result.licenses),
                            ),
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
                            // Entitlements come from the backend token response. Older
                            // backends without a licenses field keep the legacy role-only
                            // routes; new deployments should always return licenses.
                            val licenses = payload["licenses"]?.jsonArray
                                ?.map { it.jsonPrimitive.content }?.toSet()
                            // Token validity comes from the backend; older backends that
                            // do not send it get a one-hour local assumption.
                            val validUntil = payload["validUntil"]?.jsonPrimitive?.longOrNull
                                ?: (System.currentTimeMillis() + 3_600_000L)
                            call.respond(RouteTokenResponse(token, validUntil, routesFor(roles, licenses)))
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

/** Window size class of the client (X-SDUI-Viewport); older clients without it get the compact layout. */
private fun ApplicationCall.viewport(): ViewportBucket =
    ViewportBucket.fromHeaderValue(request.headers[SduiVersion.VIEWPORT_HEADER])

/**
 * Modules the caller is entitled to, read only from the verified JWT claim.
 * Never from request data: a client must not be able to grant itself a license.
 */
private fun ApplicationCall.callerModules(allowAnonymousModules: Boolean): Set<String> =
    principal<JWTPrincipal>()?.payload?.getClaim("licenses")
        ?.asList(String::class.java)?.toSet()
        ?: if (allowAnonymousModules) ALL_MODULES else emptySet()

private fun ApplicationCall.roles(): Set<String> =
    principal<JWTPrincipal>()?.payload?.getClaim("roles")?.asList(String::class.java)?.toSet()
        ?: setOf("user")

private fun ApplicationCall.username(): String? =
    principal<JWTPrincipal>()?.payload?.getClaim("username")?.asString()
