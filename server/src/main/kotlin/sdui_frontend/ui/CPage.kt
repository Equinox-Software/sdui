package sdui_frontend.ui

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import sdui_frontend.ui.component.AppComponent

@Suppress("FunctionName")
fun CPage(layout: AppComponent, data: CData): Page = Page(layout, data.toJsonElement())

@Serializable
sealed interface CData {
    data class CString(val value: String) : CData
    data class CInt(val value: Int) : CData
    data class CBoolean(val value: Boolean) : CData
    data class CLong(val value: Long) : CData
    data class CList(val list: List<String>) : CData
    data class CMapStr(val map: Map<String, String>) : CData
    data class CMap(val map: Map<String, CData>) : CData
}

fun CData.toJsonElement(): JsonElement = when (this) {
    is CData.CString -> JsonPrimitive(value)
    is CData.CInt -> JsonPrimitive(value)
    is CData.CBoolean -> JsonPrimitive(value)
    is CData.CLong -> JsonPrimitive(value)
    is CData.CList -> Json.encodeToJsonElement(list)
    is CData.CMapStr -> Json.encodeToJsonElement(map)
    is CData.CMap -> Json.encodeToJsonElement(map.mapValues { (_, value) -> value.toJsonElement() })
}

@Serializable
data class Page(val layout: AppComponent, val data: JsonElement)
