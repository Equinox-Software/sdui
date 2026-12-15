package nyx.sdui.components.base

import kotlinx.serialization.Serializable

/**
 * Payload of a TABLE component (the component's `data`).
 *
 * Column handling (search, sorting, pinning, hiding, rearranging) happens on
 * the client; cells stay keyed by column key, so the server sees a stable shape
 * no matter what the user arranges.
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
