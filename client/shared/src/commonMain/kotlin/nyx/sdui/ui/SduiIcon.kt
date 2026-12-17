package nyx.sdui.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bed
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Chair
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.DoorFront
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Euro
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Forest
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.HomeRepairService
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Laptop
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PrecisionManufacturing
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SoupKitchen
import androidx.compose.material.icons.filled.TableRestaurant
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warehouse
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Weekend
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Resolves a server-sent icon token to a Material icon.
 *
 * Servers historically send an emoji ("🛒"); newer servers may send a
 * snake_case Material icon name ("shopping_cart") instead. Both resolve to
 * the same vector here, so pages render crisp Material icons while older
 * clients keep showing the emoji text. Returns null for anything that is
 * not a single known icon token (normal text, sentences, unknown emoji) —
 * callers then render plain text.
 */
fun resolveIcon(text: String): ImageVector? {
    val token = text.trim()
    if (token.isEmpty() || token.contains(' ')) return null
    // Emoji presentation selectors (U+FE0F) vary between senders; ignore them.
    val normalized = token.replace("\uFE0F", "")
    return emojiIcons[normalized] ?: nameIcons[normalized.lowercase()]
}

private val emojiIcons: Map<String, ImageVector> = mapOf(
    "🛒" to Icons.Filled.ShoppingCart,
    "💶" to Icons.Filled.Euro,
    "🧑" to Icons.Filled.Person,
    "👤" to Icons.Filled.Person,
    // 🧑‍🤝‍🧑 people holding hands (ZWJ sequence, written as escapes on purpose)
    "🧑‍🤝‍🧑" to Icons.Filled.Group,
    "🚚" to Icons.Filled.LocalShipping,
    "👥" to Icons.Filled.People,
    "🗄" to Icons.Filled.Inventory2,
    "📦" to Icons.Filled.Warehouse,
    "🪚" to Icons.Filled.PrecisionManufacturing,
    "🧾" to Icons.AutoMirrored.Filled.ReceiptLong,
    "🔧" to Icons.Filled.Handyman,
    "✍" to Icons.Filled.Draw,
    "🖼" to Icons.Filled.Image,
    "📟" to Icons.Filled.Devices,
    "🎛" to Icons.Filled.Widgets,
    "🔔" to Icons.Filled.Notifications,
    "🧩" to Icons.Filled.Extension,
    "📇" to Icons.Filled.Info,
    "🛋" to Icons.Filled.Weekend,
    "🍴" to Icons.Filled.TableRestaurant,
    "🪑" to Icons.Filled.Chair,
    "📚" to Icons.AutoMirrored.Filled.LibraryBooks,
    "🛏" to Icons.Filled.Bed,
    "💻" to Icons.Filled.Laptop,
    "💡" to Icons.Filled.Lightbulb,
    "🧰" to Icons.Filled.HomeRepairService,
    "🚪" to Icons.Filled.DoorFront,
    "☀" to Icons.Filled.WbSunny,
    "📅" to Icons.Filled.CalendarMonth,
    "🗓" to Icons.Filled.CalendarMonth,
    "🗂" to Icons.Filled.Folder,
    "🍳" to Icons.Filled.SoupKitchen,
    "🪵" to Icons.Filled.Forest,
    "🖥" to Icons.Filled.Computer,
    "🧪" to Icons.Filled.Science,
    "📶" to Icons.Filled.Nfc,
    "🔵" to Icons.Filled.Bluetooth,
    "📍" to Icons.Filled.LocationOn,
    "📷" to Icons.Filled.PhotoCamera,
    "🔲" to Icons.Filled.QrCodeScanner,
    "🔳" to Icons.Filled.QrCodeScanner,
    "💳" to Icons.Filled.CreditCard,
    "💵" to Icons.Filled.Payments,
    "🏦" to Icons.Filled.AccountBalance,
    "🗺" to Icons.Filled.Map,
    "📊" to Icons.Filled.BarChart,
    "⌨" to Icons.Filled.Keyboard,
    "🎚" to Icons.Filled.Tune,
    "🎉" to Icons.Filled.Celebration,
)

/** Snake-case Material icon names a server may send instead of an emoji. */
private val nameIcons: Map<String, ImageVector> = mapOf(
    "shopping_cart" to Icons.Filled.ShoppingCart,
    "euro" to Icons.Filled.Euro,
    "group" to Icons.Filled.Group,
    "local_shipping" to Icons.Filled.LocalShipping,
    "people" to Icons.Filled.People,
    "person" to Icons.Filled.Person,
    "inventory" to Icons.Filled.Inventory2,
    "warehouse" to Icons.Filled.Warehouse,
    "precision_manufacturing" to Icons.Filled.PrecisionManufacturing,
    "receipt_long" to Icons.AutoMirrored.Filled.ReceiptLong,
    "receipt" to Icons.AutoMirrored.Filled.ReceiptLong,
    "handyman" to Icons.Filled.Handyman,
    "draw" to Icons.Filled.Draw,
    "image" to Icons.Filled.Image,
    "devices" to Icons.Filled.Devices,
    "widgets" to Icons.Filled.Widgets,
    "notifications" to Icons.Filled.Notifications,
    "extension" to Icons.Filled.Extension,
    "info" to Icons.Filled.Info,
    "weekend" to Icons.Filled.Weekend,
    "table_restaurant" to Icons.Filled.TableRestaurant,
    "restaurant" to Icons.Filled.TableRestaurant,
    "chair" to Icons.Filled.Chair,
    "library_books" to Icons.AutoMirrored.Filled.LibraryBooks,
    "menu_book" to Icons.AutoMirrored.Filled.LibraryBooks,
    "bed" to Icons.Filled.Bed,
    "laptop" to Icons.Filled.Laptop,
    "lightbulb" to Icons.Filled.Lightbulb,
    "home_repair_service" to Icons.Filled.HomeRepairService,
    "toolbox" to Icons.Filled.HomeRepairService,
    "door" to Icons.Filled.DoorFront,
    "wb_sunny" to Icons.Filled.WbSunny,
    "sunny" to Icons.Filled.WbSunny,
    "calendar_month" to Icons.Filled.CalendarMonth,
    "calendar" to Icons.Filled.CalendarMonth,
    "folder" to Icons.Filled.Folder,
    "soup_kitchen" to Icons.Filled.SoupKitchen,
    "forest" to Icons.Filled.Forest,
    "computer" to Icons.Filled.Computer,
    "science" to Icons.Filled.Science,
    "nfc" to Icons.Filled.Nfc,
    "bluetooth" to Icons.Filled.Bluetooth,
    "location_on" to Icons.Filled.LocationOn,
    "location" to Icons.Filled.LocationOn,
    "photo_camera" to Icons.Filled.PhotoCamera,
    "camera" to Icons.Filled.PhotoCamera,
    "qr_code_scanner" to Icons.Filled.QrCodeScanner,
    "payments" to Icons.Filled.Payments,
    "cash" to Icons.Filled.Payments,
    "account_balance" to Icons.Filled.AccountBalance,
    "bank" to Icons.Filled.AccountBalance,
    "map" to Icons.Filled.Map,
    "bar_chart" to Icons.Filled.BarChart,
    "chart" to Icons.Filled.BarChart,
    "keyboard" to Icons.Filled.Keyboard,
    "tune" to Icons.Filled.Tune,
    "sliders" to Icons.Filled.Tune,
    "celebration" to Icons.Filled.Celebration,
    "credit_card" to Icons.Filled.CreditCard,
)
