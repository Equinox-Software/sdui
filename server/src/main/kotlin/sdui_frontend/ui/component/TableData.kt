package sdui_frontend.ui.component

import kotlinx.serialization.Serializable

/**
 * Payload of a TABLE component (serialized into the component's `data`).
 *
 * The client renders it with its own column tools: search, sorting, pinning,
 * hiding and rearranging columns, plus switch/checkbox cells and optional row
 * selection - all keys stay stable, so the server never sees a reordered table.
 */
@Serializable
data class TableData(
    val columns: List<TableColumn>,
    val rows: List<TableRow>,
    /** Page-data key receiving the comma-separated selected row ids (no selection column when null). */
    val selectionKey: String? = null,
)

/** One column: [key] identifies cells, [title] is shown, [kind] is "text" (default), "check" or "switch". */
@Serializable
data class TableColumn(
    val key: String,
    val title: String,
    val kind: String = "text",
)

/** One row: stable [id] plus cell text per column key (booleans are "true"/"false"). */
@Serializable
data class TableRow(
    val id: String,
    val cells: Map<String, String>,
)
