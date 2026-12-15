package sdui_frontend.ui.type

enum class ComponentType {
    SCROLL_VERTICAL,
    SCROLL_HORIZONTAL,
    HORIZONTAL,
    BOX,
    VERTICAL,
    SELECTABLE_LIST,
    SELECTABLE_ROW,
    TEXT,
    BUTTON,
    IMAGE,
    EDIT_TEXT,
    SIGNATURE,
    DIVIDER,
    CHECKBOX,
    SWITCH,
    SLIDER,
    DROPDOWN,
    DATE,
    PROGRESS,
    BADGE,
    CHART,
    QR_CODE,
    MAP_TRAIL,
    IMAGE_CAPTURE,
    SPACER,

    /** Responsive grid; data carries "phoneColumns:tabletColumns:expandedColumns" (see ViewportBucket). */
    GRID,

    /** Swipeable image carousel; children are IMAGE components, dataKey holds the current page index. */
    IMAGE_SWIPER,

    /** Row of selectable chips; options + current value bound to dataKey. */
    CHIP_GROUP,

    /** Single-choice radio list; options + current value bound to dataKey. */
    RADIO_GROUP,

    /** Data table (see TableData): searchable, sortable, pinnable, hideable columns, switch/checkbox cells. */
    TABLE,

    /** Independently loading section: the client fetches [AppComponent.islandRoute] and shows a localised placeholder meanwhile. */
    ISLAND,

    /** Zoomable image: data is the URL, the client pinches/double-taps to zoom and drags to pan. */
    IMAGE_VIEWER,

    /** Free board: the children can be dragged around inside it. */
    DRAGGABLE,

    /** Fully custom widget: data carries its name and the client decides how to render it. */
    CUSTOM
}