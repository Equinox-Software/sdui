package sdui_frontend.pages

import io.ktor.http.decodeURLPart

/**
 * An app (route + title) a user can open. Roles decide who may use it; the
 * [module] is the licensed entitlement the backend checks on every content
 * request, so a client cannot reach a module it has not paid for just by
 * crafting a route (the UI only ever hides the tile - the server enforces it).
 */
data class SduiApp(
    val route: String,
    val titleKey: String,
    val roles: Set<String>,
    val module: String = route,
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
    SduiApp("info", "index.info", setOf("admin", "pos", "delivery", "inhouse", "warehouse")),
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
    SduiApp("swt", "index.swt", setOf("admin", "user")),
)

/** All modules that require a paid license (every app is its own module). */
val ALL_MODULES: Set<String> = SDUI_APPS.map { it.module }.toSet()

fun appsFor(roles: Set<String>, licenses: Set<String>? = null): List<SduiApp> =
    SDUI_APPS.filter { app ->
        app.roles.any { it in roles } && (licenses == null || app.module in licenses)
    }

fun routesFor(roles: Set<String>, licenses: Set<String>? = null): List<String> =
    listOf("index") + appsFor(roles, licenses).map { it.route }

/**
 * Maps any content path (including sub-routes and downloads) to the licensed
 * module that owns it. Returns null for paths that are not apps (playground
 * pages, unknown routes) - those are public.
 *
 * Segments are percent-decoded first, exactly like the router matches them:
 * otherwise "/content/%70os" reaches the POS handler while this check sees no
 * module and skips the license gate.
 */
fun moduleForContentPath(path: String): String? {
    // Decoding is only needed when the path actually contains an escape; the
    // hot path (plain routes) avoids splitting and decoding every segment.
    val decoded = if ('%' in path) {
        path.split('/').joinToString("/") { segment ->
            runCatching { segment.decodeURLPart() }.getOrDefault(segment)
        }
    } else {
        path
    }
    val rest = decoded.substringAfter("/content/", decoded).trimStart('/')
    if (rest.isEmpty()) return null
    val first = rest.substringBefore('/')
    if (first.isNotBlank()) return if (first in ALL_MODULES) first else null
    // Fall back to the first non-blank segment for unusual paths like " /pos".
    val top = rest.split('/').firstOrNull { it.isNotBlank() } ?: return null
    // Every app route is a module; sub-routes belong to their parent module.
    return if (top in ALL_MODULES) top else null
}
