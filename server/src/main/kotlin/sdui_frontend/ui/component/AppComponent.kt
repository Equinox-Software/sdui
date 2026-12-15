package sdui_frontend.ui.component

import kotlinx.serialization.Contextual
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import sdui_frontend.ui.action.CAction
import sdui_frontend.ui.style.CStyle
import sdui_frontend.ui.type.ComponentType

/**
 * One node of a server-driven UI tree. The serialized shape is the wire contract
 * consumed by the Android client: id, type, optional data/children/action/style.
 *
 * Pages are built with the Compose-like DSL in [sdui_frontend.ui.dsl].
 */
@Serializable
class AppComponent(
    val id: String,
    val type: ComponentType,
    val action: CAction? = null,
    val style: CStyle? = null,
    var data: JsonElement? = null,
    /** Page-data key the client binds this component's value to. */
    var dataKey: String? = null,
    /** Optional label for EDIT_TEXT components (falls back to the component id). */
    var label: String? = null,
    /** Event-stream path this page listens to for live updates. */
    var live: String? = null,
    /** Client-side validation rules for input components. */
    var validation: Validation? = null,
    /** Show only when this page-data key is set (and, with [visibleEquals], equals it). */
    var visibleWhen: String? = null,
    var visibleEquals: String? = null,
    /** Choices for DROPDOWN / RADIO_GROUP components. */
    var options: List<String>? = null,
    /**
     * SELECTABLE_ROW only: page-data key holding the comma-separated keys of
     * the selected rows in this group (the row's own key is [dataKey] ?: [id]).
     */
    var selectGroup: String? = null,
    /**
     * DROPDOWN only: on change, also write the chosen value to every key listed
     * in this page-data key (bulk edit of the selection).
     */
    var applyToSelection: String? = null,
    /** ISLAND only: content route the client fetches on its own (rest of the page stays interactive). */
    var islandRoute: String? = null,
    // --- page metadata (meaningful on the root component) ---
    var title: String? = null,
    /** Auto-reload the page every N seconds; null/0 = off. */
    var refreshSeconds: Int? = null,
    /** Seconds a cached copy may be shown when the server is unreachable; null = no caching. */
    var cacheSeconds: Int? = null,
    val children: MutableList<@Contextual AppComponent>? = mutableListOf(),
)
