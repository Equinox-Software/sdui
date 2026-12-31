package org.eclipse.swt

/**
 * Headless subset of SWT's style and event constants used by the
 * SWT/Tabris-to-SDUI bridge. Values are consistent within this compatibility
 * runtime; backend UI code compiled against it behaves like SWT widgets
 * without needing a display server.
 */
object SWT {
    const val NONE = 0
    const val DEFAULT = -1

    // font and widget style bits
    const val BOLD = 1 shl 0
    const val ITALIC = 1 shl 1
    const val TOGGLE = 1 shl 2
    const val PUSH = 1 shl 3
    const val RADIO = 1 shl 4
    const val CHECK = 1 shl 5
    const val MULTI = 1 shl 6
    const val DROP_DOWN = 1 shl 7
    const val HORIZONTAL = 1 shl 8
    const val VERTICAL = 1 shl 9
    const val SINGLE = 1 shl 10
    const val READ_ONLY = 1 shl 11
    const val WRAP = 1 shl 12
    const val SEARCH = 1 shl 13
    const val PASSWORD = 1 shl 14
    const val BORDER = 1 shl 15
    const val SEPARATOR = 1 shl 16
    const val SHADOW_IN = 1 shl 17
    const val SHADOW_OUT = 1 shl 18
    const val LEFT = 1 shl 19
    const val RIGHT = 1 shl 20
    const val CENTER = 1 shl 21
    const val TOP = 1 shl 22
    const val BOTTOM = 1 shl 23
    const val FILL = 1 shl 24
    const val BEGINNING = 1 shl 25
    const val END = 1 shl 26
    const val CALENDAR = 1 shl 27
    const val DATE = 1 shl 28
    const val TIME = 1 shl 29
    const val SHORT = 1 shl 30
    const val MEDIUM = 1 shl 31
    const val LONG = 1 shl 32
    const val H_SCROLL = 1 shl 33
    const val V_SCROLL = 1 shl 34
    const val SHELL_TRIM = HORIZONTAL or VERTICAL or BORDER

    // event types
    const val Selection = 1
    const val DefaultSelection = 2
    const val Modify = 3
    const val Verify = 4
    const val KeyDown = 5
    const val KeyUp = 6
    const val FocusIn = 7
    const val FocusOut = 8
    const val MouseDown = 9
    const val MouseUp = 10
    const val MouseDoubleClick = 11
    const val Paint = 12
    const val Resize = 13
    const val Dispose = 14
    const val Show = 15
    const val Hide = 16
}
