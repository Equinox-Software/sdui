package sdui_frontend.pages

/** An app (route + title) a user can open, gated by roles. */
data class SduiApp(
    val route: String,
    val titleKey: String,
    val roles: Set<String>,
)

val SDUI_APPS = listOf(
    // Sales & finance
    SduiApp("pos", "index.pos", setOf("admin", "pos")),
    SduiApp("revenue", "index.revenue", setOf("admin", "pos")),
    SduiApp("customers", "index.customers", setOf("admin", "pos", "delivery", "inhouse")),
    SduiApp("contract", "index.contract", setOf("admin", "pos", "delivery", "inhouse", "warehouse", "user")),
    // Stock & operations
    SduiApp("inventory", "index.inventory", setOf("admin", "warehouse", "pos")),
    SduiApp("warehouse", "index.warehouse", setOf("admin", "warehouse")),
    SduiApp("production", "index.production", setOf("admin", "inhouse", "warehouse")),
    SduiApp("purchasing", "index.purchasing", setOf("admin", "warehouse", "inhouse")),
    SduiApp("delivery", "index.delivery", setOf("admin", "delivery")),
    SduiApp("service", "index.service", setOf("admin", "delivery", "inhouse", "pos")),
    // Team & system
    SduiApp("inhouse", "index.inhouse", setOf("admin", "inhouse")),
    SduiApp(
        "notifications",
        "index.notifications",
        setOf("admin", "pos", "delivery", "inhouse", "warehouse", "user"),
    ),
    SduiApp("images", "index.images", setOf("admin", "user")),
    SduiApp("capabilities", "index.capabilities", setOf("admin", "user")),
    SduiApp("gallery", "index.gallery", setOf("admin", "user")),
    SduiApp("b", "index.basics", setOf("admin", "user")),
)

fun appsFor(roles: Set<String>): List<SduiApp> =
    SDUI_APPS.filter { app -> app.roles.any { it in roles } }

fun routesFor(roles: Set<String>): List<String> =
    listOf("index") + appsFor(roles).map { it.route }
