package nyx.sdui.components.base

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class Component(
    val id: String,
    val type: ComponentType,
    // might be better to use more parameters than packing it all into data
    val data: JsonElement? = null,
    val children: List<Component>? = null,
    val action: CAction? = null,
    val style: CStyle? = CStyle(),
    /** Page-data key this component's value is bound to, for live data streams. */
    val dataKey: String? = null,
    val label: String? = null,
    /** Event-stream path this page listens to for live updates. */
    val live: String? = null,
    /** Client-side validation rules for input components. */
    val validation: Validation? = null,
    /** Show only when this page-data key is set (and, with [visibleEquals], equals it). */
    val visibleWhen: String? = null,
    val visibleEquals: String? = null,
    /** Choices for DROPDOWN / RADIO_GROUP components. */
    val options: List<String>? = null,
    /**
     * SELECTABLE_ROW only: page-data key holding the comma-separated keys of
     * the selected rows in this group (the row's own key is [dataKey] ?: [id]).
     */
    val selectGroup: String? = null,
    /**
     * DROPDOWN only: on change, also write the chosen value to every key listed
     * in this page-data key (bulk edit of the selection).
     */
    val applyToSelection: String? = null,
    /** ISLAND only: content route fetched on its own while the rest of the page is already interactive. */
    val islandRoute: String? = null,
    // --- page metadata (meaningful on the root component) ---
    val title: String? = null,
    /** Auto-reload the page every N seconds; null/0 = off. */
    val refreshSeconds: Int? = null,
    /** Seconds a cached copy may be shown when the server is unreachable; null = no caching. */
    val cacheSeconds: Int? = null,
)
