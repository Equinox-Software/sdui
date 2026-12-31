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
import io.ktor.server.routing.intercept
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
import sdui_frontend.security.AUTH_RATE_LIMIT
import io.ktor.server.plugins.ratelimit.rateLimit
import sdui_frontend.security.AuthService
import sdui_frontend.security.JwtAuthenticator
import sdui_frontend.security.LoginResult
import sdui_frontend.security.authenticatedUserOrNull
import sdui_frontend.security.authenticatedUserKey
import sdui_frontend.schema.SduiSchemaDocument
import sdui_frontend.backend.BackendApi
import sdui_frontend.mvvm.PageContext
import sdui_frontend.mvvm.PageInput
import sdui_frontend.pages.ALL_MODULES
import sdui_frontend.pages.agreementsView
import sdui_frontend.pages.capabilitiesPage
import sdui_frontend.pages.cartView
import sdui_frontend.pages.checkoutView
import sdui_frontend.pages.customerDetailView
import sdui_frontend.pages.customersView
import sdui_frontend.pages.deliveryDetailView
import sdui_frontend.pages.deliveryView
import sdui_frontend.pages.indexView
import sdui_frontend.pages.inhouseView
import sdui_frontend.pages.inventoryItemView
import sdui_frontend.pages.inventoryView
import sdui_frontend.pages.invoiceDetailView
import sdui_frontend.pages.moduleForContentPath
import sdui_frontend.pages.infoCenterView
import sdui_frontend.pages.islandDemoView
import sdui_frontend.pages.shippingView
import sdui_frontend.pages.timeClockView
import sdui_frontend.pages.notificationsView
import sdui_frontend.pages.orderView
import sdui_frontend.pages.pageA
import sdui_frontend.pages.pageB
import sdui_frontend.pages.pageC
import sdui_frontend.pages.pageCapabilities
import sdui_frontend.pages.pageContract
import sdui_frontend.pages.pageClick112
import sdui_frontend.pages.pageClick122
import sdui_frontend.pages.pageD
import sdui_frontend.pages.pageData
import sdui_frontend.pages.pageGallery
import sdui_frontend.pages.pageImages
import sdui_frontend.pages.palletView
import sdui_frontend.pages.posView
import sdui_frontend.pages.productDetailView
import sdui_frontend.pages.productionView
import sdui_frontend.pages.purchaseOrderDetailView
import sdui_frontend.pages.purchasingView
import sdui_frontend.pages.receivePage
import sdui_frontend.pages.PageRenderer
import sdui_frontend.pages.respondCached
import sdui_frontend.pages.respondPage
import sdui_frontend.pages.respondPageCached
import sdui_frontend.pages.withPageAppScope
import sdui_frontend.pages.revenueView
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import sdui_frontend.pages.routesFor
import sdui_frontend.pages.serviceDetailView
import sdui_frontend.pages.serviceView
import sdui_frontend.pages.storageView
import sdui_frontend.pages.warehouseView
import sdui_frontend.swtbridge.SwtDemoPage
import sdui_frontend.swtbridge.SwtPageStore
import sdui_frontend.pages.workOrderDetailView
import sdui_frontend.viewmodel.AgreementsViewModel
import sdui_frontend.viewmodel.CartViewModel
import sdui_frontend.viewmodel.CheckoutViewModel
import sdui_frontend.viewmodel.CustomerDetailViewModel
import sdui_frontend.viewmodel.CustomersUiState
import sdui_frontend.viewmodel.CustomersViewModel
import sdui_frontend.viewmodel.DeliveryDetailViewModel
import sdui_frontend.viewmodel.DeliveryViewModel
import sdui_frontend.viewmodel.HomeViewModel
import sdui_frontend.viewmodel.InhouseViewModel
import sdui_frontend.viewmodel.InventoryItemViewModel
import sdui_frontend.viewmodel.InventoryViewModel
import sdui_frontend.viewmodel.InvoiceDetailViewModel
import sdui_frontend.viewmodel.NotificationsViewModel
import sdui_frontend.viewmodel.OrderViewModel
import sdui_frontend.viewmodel.PalletViewModel
import sdui_frontend.viewmodel.PosViewModel
import sdui_frontend.viewmodel.ProductDetailViewModel
import sdui_frontend.viewmodel.ProductionViewModel
import sdui_frontend.viewmodel.PurchaseOrderDetailViewModel
import sdui_frontend.viewmodel.PurchasingViewModel
import sdui_frontend.viewmodel.RevenueViewModel
import sdui_frontend.viewmodel.ServiceDetailViewModel
import sdui_frontend.viewmodel.ServiceViewModel
import sdui_frontend.viewmodel.StorageViewModel
import sdui_frontend.viewmodel.WarehouseViewModel
import sdui_frontend.viewmodel.WorkOrderDetailViewModel
import sdui_frontend.viewmodel.InfoCenterViewModel
import sdui_frontend.viewmodel.ShippingViewModel
import sdui_frontend.viewmodel.TimeClockViewModel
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
    authenticator: JwtAuthenticator,
    backendApi: BackendApi,
    theme: ThemeConfig,
    /** Demo/test only: let callers without a token use every module. */
    allowAnonymousModules: Boolean = false,
) {
    install(Resources)
    install(SSE)
    installVersionCheck()

    val runtime = ServerRuntime()
    val pageRenderer = PageRenderer(backendApi)

    // Backend MVVM: Routing is only the controller - it builds the typed
    // PageInput/PageContext, the ViewModel (model + intents -> UiState) runs,
    // and the View (pages/*View) renders the UiState as SDUI. See mvvm/.
    val homeViewModel = HomeViewModel { runtime.info(demoData = backendHost == null) }
    val posViewModel = PosViewModel(backendApi)
    val productDetailViewModel = ProductDetailViewModel(backendApi)
    val cartViewModel = CartViewModel(backendApi)
    val checkoutViewModel = CheckoutViewModel(backendApi)
    val orderViewModel = OrderViewModel(backendApi)
    val deliveryViewModel = DeliveryViewModel(backendApi)
    val deliveryDetailViewModel = DeliveryDetailViewModel(backendApi)
    val inhouseViewModel = InhouseViewModel(backendApi)
    val warehouseViewModel = WarehouseViewModel(backendApi)
    val palletViewModel = PalletViewModel(backendApi)
    val storageViewModel = StorageViewModel(backendApi)
    val revenueViewModel = RevenueViewModel(backendApi)
    val invoiceDetailViewModel = InvoiceDetailViewModel(backendApi)
    val inventoryViewModel = InventoryViewModel(backendApi)
    val inventoryItemViewModel = InventoryItemViewModel(backendApi)
    val customersViewModel = CustomersViewModel(backendApi)
    val customerDetailViewModel = CustomerDetailViewModel(backendApi)
    val productionViewModel = ProductionViewModel(backendApi)
    val workOrderDetailViewModel = WorkOrderDetailViewModel(backendApi)
    val purchasingViewModel = PurchasingViewModel(backendApi)
    val purchaseOrderDetailViewModel = PurchaseOrderDetailViewModel(backendApi)
    val serviceViewModel = ServiceViewModel(backendApi)
    val serviceDetailViewModel = ServiceDetailViewModel(backendApi)
    val agreementsViewModel = AgreementsViewModel(backendApi)
    val notificationsViewModel = NotificationsViewModel(backendApi)
    val infoCenterViewModel = InfoCenterViewModel(backendApi)
    val timeClockViewModel = TimeClockViewModel(backendApi)
    val shippingViewModel = ShippingViewModel(backendApi)

    routing {
        /**
         * Content pages run on every client: native clients may send GET (with a
         * body), browsers forbid bodies on GET, so the web client uses POST.
         * Every content handler goes through here, which also enforces module
         * licenses from the signed JWT claim before any page data is produced.
         * Hiding a tile in the UI is cosmetic - this is the real gate.
         */
        fun Route.guarded(path: String?, handler: suspend RoutingContext.() -> Unit) {
            val wrapped: suspend RoutingContext.() -> Unit = wrapped@{
                if (!authenticator.authenticateOptional(call)) return@wrapped
                // Cheap first line against memory exhaustion: no page needs a
                // bigger body (the largest legit payload is a signature).
                val contentLength = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
                if (contentLength != null && contentLength > MAX_REQUEST_BYTES) {
                    call.respond(
                        HttpStatusCode.PayloadTooLarge,
                        BackendError(HttpStatusCode.PayloadTooLarge, "The request is too large."),
                    )
                    return@wrapped
                }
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

        // Unauthenticated probe for load balancers: cheap, no backend call, and
        // it names the instance that answered.
        get("/health") {
            call.respond(
                sdui_frontend.model.HealthResponse(
                    instance = sdui_frontend.config.Instance.id,
                    server = SduiVersion.SERVER,
                    api = SduiVersion.API,
                ),
            )
        }
        get("/theme") {
            call.respond(theme)
        }
        get("/schema/{name}") {
            val name = call.parameters["name"].orEmpty()
            val document = SduiSchemaDocument.fromFile(name)
            when {
                document != null -> call.respondText(document.text, ContentType.parse("application/schema+json"))
                name == nyx.tabris.schema.TabrisSchemaValidator.file ->
                    call.respondText(nyx.tabris.schema.TabrisSchemaValidator.schemaText, ContentType.parse("application/schema+json"))
                else -> call.respond(HttpStatusCode.NotFound, BackendError(HttpStatusCode.NotFound, "Unknown schema."))
            }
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
            getOrPost("index") {
                call.respondPageCached(pageRenderer, variant = runtime.uptimeText()) {
                    val state = homeViewModel.uiState(
                        roles = call.roles(),
                        licenses = call.callerModules(allowAnonymousModules),
                        username = call.username(),
                    )
                    indexView(call.messages(), state)
                }
            }
            getOrPost("a") { call.respondCached(pageA) }
            getOrPost("b") { call.respondCached(pageB.forLanguage(call.language())) }
            getOrPost("c") { call.respondCached(pageC) }
            getOrPost("d") { call.respondCached(pageD) }
            getOrPost("images") { call.respondCached(pageImages.forLanguage(call.language())) }
            getOrPost("capabilities") { call.respondCached(pageCapabilities.forLanguage(call.language())) }
            getOrPost("contract") { call.respondCached(pageContract.forLanguage(call.language())) }
            getOrPost("contract/list") {
                call.respondPageCached(pageRenderer) {
                    agreementsView(call.messages(), agreementsViewModel.uiState(PageInput.Empty, call.pageContext()))
                }
            }
            getOrPost("gallery") { call.respondCached(pageGallery.forLanguage(call.language())) }
            val swtDemo = SwtDemoPage()
            getOrPost("swt") {
                call.respondPage(swtDemo.render(call.messages(), call.pageInput()))
            }
            getOrPost("swt/{name}") {
                val name = call.parameters["name"].orEmpty()
                val json = SwtPageStore.loadValidated(name)
                if (json == null) {
                    call.respond(HttpStatusCode.NotFound, BackendError(HttpStatusCode.NotFound, call.messages()["swt.sampleMissing"]))
                } else {
                    call.respondText(json, ContentType.Application.Json)
                }
            }
            getOrPost("notifications") {
                call.respondPageCached(pageRenderer) {
                    notificationsView(call.messages(), notificationsViewModel.uiState(call.pageInput(), call.pageContext()))
                }
            }
            getOrPost("notifications/clear") {
                call.withPageAppScope {
                    call.respondPage(
                        notificationsView(
                            call.messages(),
                            notificationsViewModel.uiState(PageInput.of("clear" to "1"), call.pageContext()),
                        ),
                    )
                }
            }

            getOrPost("info") {
                call.respondPageCached(pageRenderer) {
                    infoCenterView(call.messages(), infoCenterViewModel.uiState(call.pageInput(), call.pageContext()))
                }
            }

            // Content of an island: fetched by the client after the page is shown.
            getOrPost("island/demo") { call.respondPageCached(pageRenderer) { islandDemoView(call.messages()) } }

            getOrPost("contract/pdf") {
                val input = call.pageInput()
                val messages = call.messages()
                val name = input.string("name").trim().take(100)
                val signature = SignatureData.parseOrNull(input.stringOrNull("signature"))
                if (name.length < 2) {
                    call.respond(HttpStatusCode.BadRequest, BackendError(HttpStatusCode.BadRequest, messages["contract.nameRequired"]))
                    return@getOrPost
                }
                if (signature == null || signature.isEmpty) {
                    call.respond(HttpStatusCode.BadRequest, BackendError(HttpStatusCode.BadRequest, messages["contract.signatureRequired"]))
                    return@getOrPost
                }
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
                call.respondPageCached(pageRenderer) { Text(call.pageInput().string("abTpuT")) }
            }

            route("pos") {
                getOrPost {
                    call.respondPageCached(pageRenderer) { posView(call.messages(), posViewModel.uiState(call.pageInput(), call.pageContext())) }
                }

                getOrPost("product") {
                    call.respondPageCached(pageRenderer) { productDetailView(call.messages(), productDetailViewModel.uiState(call.pageInput(), call.pageContext())) }
                }

                getOrPost("cart") {
                    call.respondPageCached(pageRenderer) { cartView(call.messages(), cartViewModel.uiState(call.pageInput(), call.pageContext())) }
                }

                getOrPost("checkout") {
                    call.respondPageCached(pageRenderer) { checkoutView(call.messages(), checkoutViewModel.uiState(call.pageInput(), call.pageContext())) }
                }

                getOrPost("order") {
                    call.respondPageCached(pageRenderer) { orderView(call.messages(), orderViewModel.uiState(call.pageInput(), call.pageContext())) }
                }
            }

            route("delivery") {
                getOrPost {
                    call.respondPageCached(pageRenderer) { deliveryView(call.messages(), deliveryViewModel.uiState(call.pageInput(), call.pageContext())) }
                }

                getOrPost("detail") {
                    call.respondPageCached(pageRenderer) { deliveryDetailView(call.messages(), deliveryDetailViewModel.uiState(call.pageInput(), call.pageContext())) }
                }
            }

            route("inhouse") {
                getOrPost {
                    call.respondPageCached(pageRenderer) { inhouseView(call.messages(), inhouseViewModel.uiState(call.pageInput(), call.pageContext())) }
                }

                getOrPost("time") {
                    call.withPageAppScope {
                        call.respondPage(timeClockView(call.messages(), timeClockViewModel.uiState(call.pageInput(), call.pageContext())))
                    }
                }
            }

            route("warehouse") {
                getOrPost {
                    call.respondPageCached(pageRenderer) { warehouseView(call.messages(), warehouseViewModel.uiState(call.pageInput(), call.pageContext())) }
                }

                getOrPost("receive") { call.respondPageCached(pageRenderer) { receivePage(call.messages()) } }

                getOrPost("pallet") {
                    call.respondPageCached(pageRenderer) { palletView(call.messages(), palletViewModel.uiState(call.pageInput(), call.pageContext())) }
                }

                getOrPost("storage") {
                    call.respondPageCached(pageRenderer) { storageView(call.messages(), storageViewModel.uiState(call.pageInput(), call.pageContext())) }
                }

                getOrPost("ship") {
                    call.respondPageCached(pageRenderer) { shippingView(call.messages(), shippingViewModel.uiState(call.pageInput(), call.pageContext())) }
                }
            }

            // --- Revenue ---

            route("revenue") {
                getOrPost {
                    call.respondPageCached(pageRenderer) { revenueView(call.messages(), revenueViewModel.uiState(call.pageInput(), call.pageContext())) }
                }

                getOrPost("invoice") {
                    call.respondPageCached(pageRenderer) { invoiceDetailView(call.messages(), invoiceDetailViewModel.uiState(call.pageInput(), call.pageContext())) }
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
                    call.respondPageCached(pageRenderer) { inventoryView(call.messages(), inventoryViewModel.uiState(call.pageInput(), call.pageContext())) }
                }

                getOrPost("item") {
                    call.respondPageCached(pageRenderer) { inventoryItemView(call.messages(), inventoryItemViewModel.uiState(call.pageInput(), call.pageContext())) }
                }
            }

            // --- Customers ---

            route("customers") {
                getOrPost {
                    call.respondPageCached(pageRenderer) {
                        val context = call.pageContext()
                        // Creating a customer in select mode continues at checkout - a
                        // navigation decision, so the controller maps the UiState here.
                        when (val state = customersViewModel.uiState(call.pageInput(), context)) {
                            is CustomersUiState.Listing -> customersView(context.messages, state)
                            is CustomersUiState.RedirectToCheckout -> checkoutView(
                                context.messages,
                                checkoutViewModel.uiState(
                                    PageInput.of("payment" to state.payment, "customer" to state.customerId),
                                    context,
                                ),
                            )
                        }
                    }
                }

                getOrPost("detail") {
                    call.respondPageCached(pageRenderer) { customerDetailView(call.messages(), customerDetailViewModel.uiState(call.pageInput(), call.pageContext())) }
                }
            }

            // --- Production ---

            route("production") {
                getOrPost { call.respondPageCached(pageRenderer) { productionView(call.messages(), productionViewModel.uiState(call.pageInput(), call.pageContext())) } }

                getOrPost("detail") {
                    call.respondPageCached(pageRenderer) { workOrderDetailView(call.messages(), workOrderDetailViewModel.uiState(call.pageInput(), call.pageContext())) }
                }
            }

            // --- Purchasing ---

            route("purchasing") {
                getOrPost { call.respondPageCached(pageRenderer) { purchasingView(call.messages(), purchasingViewModel.uiState(call.pageInput(), call.pageContext())) } }

                getOrPost("detail") {
                    call.respondPageCached(pageRenderer) { purchaseOrderDetailView(call.messages(), purchaseOrderDetailViewModel.uiState(call.pageInput(), call.pageContext())) }
                }
            }

            // --- Service & repairs ---

            route("service") {
                getOrPost { call.respondPageCached(pageRenderer) { serviceView(call.messages(), serviceViewModel.uiState(call.pageInput(), call.pageContext())) } }

                getOrPost("detail") {
                    call.respondPageCached(pageRenderer) { serviceDetailView(call.messages(), serviceDetailViewModel.uiState(call.pageInput(), call.pageContext())) }
                }
            }
        }

        // Live streams are per signed-in user: the identity comes from the token,
        // never from a query parameter anyone could set.
        val events = route("events") {}
        events.intercept(ApplicationCallPipeline.Call) {
            if (authenticator.require(call) == null) finish()
        }
        events.sse("/notifications") {
                // A periodic comment makes a dropped connection fail on send,
                // which cancels this session - without it the collector and the
                // socket would linger until the next notification.
                val heartbeat = launch {
                    while (isActive) {
                        delay(SSE_HEARTBEAT_MS)
                        send(ServerSentEvent(id = "keep-alive"))
                    }
                }
                val user = call.username().orEmpty()
                try {
                    backendApi.notificationEvents(user).collect { notification ->
                        send(
                            ServerSentEvent(
                                data = pageJson.encodeToString(sdui_frontend.domain.Notification.serializer(), notification),
                                event = "notification",
                            ),
                        )
                    }
                } finally {
                    heartbeat.cancel()
                }
        }

        events.sse("/warehouse") {
                val heartbeat = launch {
                    while (isActive) {
                        delay(SSE_HEARTBEAT_MS)
                        send(ServerSentEvent(id = "keep-alive"))
                    }
                }
                val warehouse = call.request.queryParameters["warehouse"] ?: "WH-1"
                try {
                    backendApi.warehouseEvents(warehouse).collect { event ->
                        send(ServerSentEvent(data = pageJson.encodeToString(WarehouseEvent.serializer(), event), event = "warehouse"))
                    }
                } finally {
                    heartbeat.cancel()
                }
        }

        post("/capability-result") {
            val input = call.pageInput()
            call.respondPageCached(pageRenderer) { Column { Text(input.values.toString()) } }
        }

        route("auth") {
            // Same limiter as the legacy /auth2 login: brute force is brute force.
            rateLimit(AUTH_RATE_LIMIT) {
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
        }

        post("/click{id}") {
            when (val id = call.parameters["id"]) {
                "122" -> call.respondCached(pageClick122)
                "112" -> call.respondCached(pageClick112)

                "666" -> {
                    val enteredText = call.pageInput().string("abTuT")
                    call.respondPage(
                        Column {
                            Image("https://cdn.wallpapersafari.com/46/29/MTLnRp.jpg")
                            Text("Helltthppo!")
                            Text(enteredText)
                        },
                    )
                }

                "777" -> {
                    val enteredText = call.pageInput().string("abTuT")
                    call.respondPage(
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

/** The request as a ViewModel sees it: typed input + resolved caller context (no Ktor types below this line). */
private suspend fun ApplicationCall.pageInput(): PageInput = PageInput(pageData())

private fun ApplicationCall.pageContext(): PageContext =
    PageContext(messages = messages(), username = username(), viewport = viewport())

/** Window size class of the client (X-SDUI-Viewport); older clients without it get the compact layout. */
private fun ApplicationCall.viewport(): ViewportBucket =
    ViewportBucket.fromHeaderValue(request.headers[SduiVersion.VIEWPORT_HEADER])

/**
 * Modules the caller is entitled to, read only from the verified JWT claim.
 * Never from request data: a client must not be able to grant itself a license.
 */
private fun ApplicationCall.callerModules(allowAnonymousModules: Boolean): Set<String> =
    authenticatedUserOrNull()?.licenses ?: if (allowAnonymousModules) ALL_MODULES else emptySet()

private fun ApplicationCall.roles(): Set<String> =
    authenticatedUserOrNull()?.roles ?: setOf("user")

private fun ApplicationCall.username(): String? = authenticatedUserOrNull()?.username

/** Largest accepted content request body (the biggest legit payload is a signature). */
private const val MAX_REQUEST_BYTES = 2L * 1024 * 1024

/** How often a live stream writes a keep-alive event to notice dropped clients. */
private const val SSE_HEARTBEAT_MS = 15_000L
