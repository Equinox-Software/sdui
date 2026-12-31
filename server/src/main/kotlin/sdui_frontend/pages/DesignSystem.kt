package sdui_frontend.pages

import sdui_frontend.domain.DeliveryStatus
import sdui_frontend.domain.toEuro
import sdui_frontend.ui.action.CAction
import sdui_frontend.ui.component.AppComponent
import sdui_frontend.ui.dsl.Box
import sdui_frontend.ui.dsl.Column
import sdui_frontend.ui.dsl.Grid
import sdui_frontend.ui.dsl.LazyColumn
import sdui_frontend.ui.dsl.LazyRow
import sdui_frontend.ui.dsl.Modifier
import sdui_frontend.ui.dsl.Row
import sdui_frontend.ui.dsl.SduiModifier
import sdui_frontend.ui.dsl.Text
import sdui_frontend.ui.dsl.UiScope
import sdui_frontend.ui.dsl.navigate

// --- design tokens (mirrors of the theme.json light palette + soft tints) ---

internal val C_PRIMARY = 0xFF6650A4
internal val C_PRIMARY_DARK = 0xFF381E72
internal val C_LAVENDER = 0xFFEADDFF
internal val C_WHITE = 0xFFFFFFFF
internal val C_WHITE_SOFT = 0xD9FFFFFF
internal val C_INK = 0xFF1C1B1F
internal val C_MUTED = 0xFF625B71
internal val C_CARD = 0xFFF4EFFA
internal val C_GHOST = 0xFFE8DEF8
internal val C_SUCCESS = 0xFF2E7D32
internal val C_SUCCESS_BG = 0xFFE4F2E7
internal val C_GREEN_BG = 0xFFE4F2E7
internal val C_TEAL = 0xFF00696D
internal val C_BLUE = 0xFF1565C0
internal val C_AMBER = 0xFF8A5A00
internal val C_ROSE = 0xFF7D5260
internal val C_GREEN = 0xFF2E5E4E
internal val C_SLATE = 0xFF455A64
internal val C_BROWN = 0xFF6D4C41

// Soft semantic tints used for page headers, status pills and notice banners.
internal val C_PRIMARY_TINT = 0xFFEDE5FA
internal val C_PRIMARY_DARK_TINT = 0xFFE7DFF8
internal val C_TEAL_BG = 0xFFD8EEEE
internal val C_BLUE_BG = 0xFFDDEAF9
internal val C_AMBER_BG = 0xFFFFEBC7
internal val C_ROSE_BG = 0xFFF6E3EA
internal val C_BROWN_BG = 0xFFF2E7DF
internal val C_SLATE_BG = 0xFFE5ECF0
internal val C_WARN_BG = 0xFFFFEACB
internal val C_ERROR = 0xFFB3261E
internal val C_ERROR_BG = 0xFFF9DEDC
internal val C_DANGER_BG = 0xFFF6DDDA
internal val C_TRACK = 0xFFE3DDF0

internal fun tintFor(color: Long): Long = when (color) {
    C_PRIMARY -> C_PRIMARY_TINT
    C_PRIMARY_DARK -> C_PRIMARY_DARK_TINT
    C_TEAL -> C_TEAL_BG
    C_GREEN -> C_GREEN_BG
    C_SUCCESS -> C_SUCCESS_BG
    C_BLUE -> C_BLUE_BG
    C_AMBER -> C_AMBER_BG
    C_ROSE -> C_ROSE_BG
    C_BROWN -> C_BROWN_BG
    C_SLATE -> C_SLATE_BG
    C_ERROR -> C_ERROR_BG
    else -> C_LAVENDER
}

internal fun deliveryStatusColor(status: DeliveryStatus): Long = when (status) {
    DeliveryStatus.OPEN -> C_AMBER
    DeliveryStatus.ON_THE_WAY -> C_BLUE
    DeliveryStatus.DELIVERED -> C_SUCCESS
}

internal data class AppStyle(
    val icon: String,
    val color: Long,
    val tint: Long,
    val descKey: String,
)

internal val appStyles = mapOf(
    "index" to AppStyle("🖥", C_PRIMARY, C_PRIMARY_TINT, "index.subtitle"),
    "pos" to AppStyle("🛒", C_PRIMARY, C_PRIMARY_TINT, "index.pos.desc"),
    "revenue" to AppStyle("💶", C_GREEN, C_GREEN_BG, "index.revenue.desc"),
    "customers" to AppStyle("🧑‍🤝‍🧑", C_BLUE, C_BLUE_BG, "index.customers.desc"),
    "delivery" to AppStyle("🚚", C_TEAL, C_TEAL_BG, "index.delivery.desc"),
    "inhouse" to AppStyle("👥", C_ROSE, C_ROSE_BG, "index.inhouse.desc"),
    "inventory" to AppStyle("🗄️", C_AMBER, C_AMBER_BG, "index.inventory.desc"),
    "warehouse" to AppStyle("📦", C_BROWN, C_BROWN_BG, "index.warehouse.desc"),
    "production" to AppStyle("🪚", C_SLATE, C_SLATE_BG, "index.production.desc"),
    "purchasing" to AppStyle("🧾", C_PRIMARY_DARK, C_PRIMARY_DARK_TINT, "index.purchasing.desc"),
    "service" to AppStyle("🔧", C_TEAL, C_TEAL_BG, "index.service.desc"),
    "contract" to AppStyle("✍️", C_GREEN, C_GREEN_BG, "index.contract.desc"),
    "images" to AppStyle("🖼️", C_SLATE, C_SLATE_BG, "index.images.desc"),
    "capabilities" to AppStyle("📟", C_PRIMARY_DARK, C_PRIMARY_DARK_TINT, "index.capabilities.desc"),
    "gallery" to AppStyle("🎛️", C_TEAL, C_TEAL_BG, "index.gallery.desc"),
    "notifications" to AppStyle("🔔", C_ROSE, C_ROSE_BG, "index.notifications.desc"),
    "b" to AppStyle("🧩", C_BROWN, C_BROWN_BG, "index.basics.desc"),
    "swt" to AppStyle("🔌", C_PRIMARY_DARK, C_PRIMARY_DARK_TINT, "index.swt.desc"),
    "info" to AppStyle("📇", C_GREEN, C_GREEN_BG, "index.info.desc"),
)

/** Homescreen groups (message key -> app routes), in display order. */
internal val appGroups: List<Pair<String, List<String>>> = listOf(
    "index.group.sales" to listOf("pos", "revenue", "customers", "contract"),
    "index.group.operations" to listOf("inventory", "warehouse", "production", "purchasing", "delivery", "service"),
    "index.group.system" to listOf("inhouse", "notifications", "images", "capabilities", "gallery", "b", "swt", "info"),
)

internal fun styleFor(route: String?): AppStyle =
    route?.let { appStyles[it] } ?: AppStyle("✨", C_PRIMARY, C_PRIMARY_TINT, "index.subtitle")

// --- layout primitives ---

/** Standard page root: consistent gutters, rhythm and top-bar title. */
internal fun pageRoot(
    title: String? = null,
    refreshSeconds: Int? = null,
    cacheSeconds: Int? = null,
    content: UiScope.() -> Unit,
): AppComponent = LazyColumn(
    Modifier.fillMaxWidth().padding(horizontal = 16, vertical = 12).spacing(16),
    content = content,
).apply {
    this.title = title
    this.refreshSeconds = refreshSeconds
    this.cacheSeconds = cacheSeconds
}

/** Compact tinted page header with module icon, title, subtitle and optional badge. */
internal fun UiScope.pageHeader(
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    route: String? = null,
    icon: String? = null,
    accent: Long? = null,
    tint: Long? = null,
) {
    val style = styleFor(route)
    val color = accent ?: style.color
    val background = tint ?: style.tint
    val symbol = icon ?: style.icon
    Box(Modifier.fillMaxWidth().color(background).corner(28).padding(20)) {
        Row(Modifier.fillMaxWidth().spacing(14)) {
            Box(Modifier.width(54).height(54).color(color).corner(18).center()) {
                Text(symbol, Modifier.color(C_WHITE).fontSize(25))
            }
            Column(Modifier.weight(1f).spacing(4)) {
                Text(title, Modifier.color(C_INK).fontSize(24).bold())
                subtitle?.let { Text(it, Modifier.color(C_MUTED).fontSize(13)) }
                badge?.let { pill(it, color, C_WHITE) }
            }
        }
    }
}

internal fun UiScope.sectionTitle(text: String, accent: Long = C_PRIMARY) {
    Row(Modifier.fillMaxWidth().padding(top = 2).spacing(10)) {
        Box(Modifier.width(4).height(16).color(accent).corner(2)) {}
        Text(text, Modifier.weight(1f).color(C_INK).fontSize(18).bold())
    }
}

internal fun UiScope.card(
    background: Long = C_CARD,
    content: UiScope.() -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().color(background).corner(22).padding(16).spacing(10),
    ) {
        content()
    }
}

internal fun UiScope.softPanel(color: Long = C_PRIMARY, content: UiScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().color(tintFor(color)).corner(22).padding(16).spacing(8),
    ) {
        content()
    }
}

internal fun UiScope.pill(text: String, color: Long, background: Long = tintFor(color)) {
    Box(Modifier.color(background).corner(16).padding(vertical = 5, horizontal = 10)) {
        Text(text, Modifier.color(color).fontSize(12).bold())
    }
}

internal fun UiScope.statusPill(text: String, color: Long = C_SUCCESS) {
    pill(text, color, tintFor(color))
}

internal fun UiScope.iconTile(icon: String, color: Long = C_PRIMARY, size: Int = 46, corner: Int = 15) {
    Box(Modifier.width(size).height(size).color(tintFor(color)).corner(corner).center()) {
        Text(icon, Modifier.color(color).fontSize(22))
    }
}

internal fun UiScope.avatarTile(initials: String, color: Long = C_PRIMARY, size: Int = 46) {
    Box(Modifier.width(size).height(size).color(color).corner(size / 2).center()) {
        Text(initials, Modifier.color(C_WHITE).fontSize(14).bold())
    }
}

internal fun UiScope.primaryButton(text: String, onClick: CAction.() -> Unit) {
    Button(
        text,
        Modifier.fillMaxWidth().color(C_PRIMARY).corner(16).fontSize(15).bold(),
        onClick,
    )
}

internal fun UiScope.ghostButton(text: String, onClick: CAction.() -> Unit) {
    Button(
        text,
        Modifier.fillMaxWidth().color(C_GHOST).corner(16).fontSize(15).bold(),
        onClick,
    )
}

internal fun UiScope.accentButton(
    text: String,
    modifier: SduiModifier = Modifier,
    color: Long = C_PRIMARY,
    onClick: CAction.() -> Unit,
) {
    Button(text, modifier.color(color).corner(16).fontSize(14).bold(), onClick)
}

internal fun UiScope.softButton(
    text: String,
    modifier: SduiModifier = Modifier,
    onClick: CAction.() -> Unit,
) {
    Button(text, modifier.color(C_GHOST).corner(16).fontSize(14).bold(), onClick)
}

internal fun UiScope.totalCard(label: String, totalCents: Int) {
    Column(
        Modifier.fillMaxWidth().color(C_PRIMARY_DARK).corner(24).padding(20).spacing(2),
    ) {
        Text(label, Modifier.color(C_LAVENDER).fontSize(12).bold())
        Text(totalCents.toEuro(), Modifier.color(C_WHITE).fontSize(28).bold())
    }
}

internal fun UiScope.navRow(
    icon: String,
    title: String,
    subtitle: String,
    color: Long = C_CARD,
    route: String,
    vararg payload: Pair<String, String>,
) {
    Row(
        Modifier.fillMaxWidth().color(color).corner(20).padding(14),
        action = { navigate(route, *payload) },
    ) {
        iconTile(icon, C_PRIMARY, size = 46, corner = 15)
        Column(Modifier.padding(start = 12).weight(1f).spacing(2)) {
            Text(title, Modifier.color(C_INK).fontSize(15).bold())
            if (subtitle.isNotBlank()) {
                Text(subtitle, Modifier.color(C_MUTED).fontSize(12))
            }
        }
        Text("›", Modifier.padding(start = 8, top = 2).color(C_MUTED).fontSize(24).bold())
    }
}

internal data class StatCardInfo(val label: String, val value: String, val icon: String, val color: Long)

internal fun UiScope.statGrid(
    stats: List<StatCardInfo>,
    phoneColumns: Int = 2,
    tabletColumns: Int = 2,
    expandedColumns: Int = 4,
) {
    if (stats.isEmpty()) return
    Grid(
        phoneColumns = phoneColumns,
        tabletColumns = tabletColumns,
        expandedColumns = expandedColumns,
        modifier = Modifier.fillMaxWidth().spacing(10),
    ) {
        stats.forEach { stat ->
            Column(Modifier.fillMaxWidth().color(C_CARD).corner(20).padding(14).spacing(6)) {
                iconTile(stat.icon, stat.color, size = 34, corner = 12)
                Text(stat.label, Modifier.color(C_MUTED).fontSize(12).bold())
                Text(stat.value, Modifier.color(C_INK).fontSize(20).bold())
            }
        }
    }
}

internal fun UiScope.emptyState(text: String, icon: String = "✨", accent: Long = C_PRIMARY) {
    Row(Modifier.fillMaxWidth().color(C_CARD).corner(22).padding(18).spacing(12)) {
        iconTile(icon, accent, size = 42, corner = 14)
        Text(text, Modifier.weight(1f).color(C_MUTED).fontSize(14))
    }
}

internal fun UiScope.noticeBanner(text: String, color: Long = C_SUCCESS, icon: String? = null) {
    Row(Modifier.fillMaxWidth().color(tintFor(color)).corner(18).padding(14).spacing(10)) {
        icon?.let {
            Box(Modifier.width(32).height(32).color(C_WHITE).corner(11).center()) {
                Text(it, Modifier.color(color).fontSize(18))
            }
        }
        Text(text, Modifier.weight(1f).color(C_INK).fontSize(14).bold())
    }
}

internal data class FilterItem(val label: String, val selected: Boolean, val action: CAction.() -> Unit)

internal fun UiScope.filterRow(items: List<FilterItem>, accent: Long = C_PRIMARY) {
    LazyRow(Modifier.fillMaxWidth().spacing(8)) {
        items.forEach { item ->
            Button(
                item.label,
                Modifier.color(if (item.selected) accent else C_CARD).corner(18).fontSize(14).bold(),
                item.action,
            )
        }
    }
}

internal fun initials(name: String): String =
    name.split(" ").mapNotNull { it.firstOrNull() }.take(2).joinToString("").uppercase()
