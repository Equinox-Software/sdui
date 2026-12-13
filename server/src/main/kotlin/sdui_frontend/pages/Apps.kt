package sdui_frontend.pages

/** An app (route + title) a user can open, gated by roles. */
data class SduiApp(
    val route: String,
    val titleKey: String,
    val roles: Set<String>,
)

val SDUI_APPS = listOf(
    SduiApp("pos", "index.pos", setOf("admin", "pos")),
    SduiApp("delivery", "index.delivery", setOf("admin", "delivery")),
    SduiApp("inhouse", "index.inhouse", setOf("admin", "inhouse")),
    SduiApp("warehouse", "index.warehouse", setOf("admin", "warehouse")),
    SduiApp("contract", "index.contract", setOf("admin", "pos", "delivery", "inhouse", "warehouse", "user")),
    SduiApp("images", "index.images", setOf("admin", "user")),
    SduiApp("capabilities", "index.capabilities", setOf("admin", "user")),
    SduiApp("gallery", "index.gallery", setOf("admin", "user")),
    SduiApp(
        "notifications",
        "index.notifications",
        setOf("admin", "pos", "delivery", "inhouse", "warehouse", "user"),
    ),
    SduiApp("b", "index.basics", setOf("admin", "user")),
)

fun appsFor(roles: Set<String>): List<SduiApp> =
    SDUI_APPS.filter { app -> app.roles.any { it in roles } }

fun routesFor(roles: Set<String>): List<String> =
    listOf("index") + appsFor(roles).map { it.route }
