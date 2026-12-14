package sdui_frontend.ui.viewport

/**
 * Window size class of the client, from its `X-SDUI-Viewport` header
 * (Material-style width breakpoints: compact < 600dp, medium 600-839dp,
 * expanded >= 840dp - the client measures its window, the server only
 * receives the class name).
 *
 * Most responsive behaviour needs no server round-trip: the client resolves
 * `GRID` column counts locally per bucket. The bucket matters when the
 * server should restructure a page (two-pane instead of stacked, different
 * sections) - older clients that send no header get [COMPACT] and the
 * classic single-column layout.
 */
enum class ViewportBucket {
    COMPACT,
    MEDIUM,
    EXPANDED,
    ;

    /** Columns for a bucket-aware server-chunked list. */
    val listColumns: Int
        get() = when (this) {
            COMPACT -> 1
            MEDIUM -> 2
            EXPANDED -> 3
        }

    companion object {
        fun fromHeaderValue(value: String?): ViewportBucket =
            entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) } ?: COMPACT
    }
}
