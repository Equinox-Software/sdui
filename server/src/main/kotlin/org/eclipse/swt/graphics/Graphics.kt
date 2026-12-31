package org.eclipse.swt.graphics

/** Minimal colour model, compatible with SWT's RGB/Color usage. */
data class RGB(val red: Int, val green: Int, val blue: Int) {
    fun toArgb(): Long =
        (0xFFL shl 24) or
            ((red.coerceIn(0, 255).toLong()) shl 16) or
            ((green.coerceIn(0, 255).toLong()) shl 8) or
            blue.coerceIn(0, 255).toLong()

    companion object {
        @JvmStatic
        fun fromArgb(argb: Long): RGB = RGB(
            ((argb shr 16) and 0xFF).toInt(),
            ((argb shr 8) and 0xFF).toInt(),
            (argb and 0xFF).toInt(),
        )
    }
}

data class Point(var x: Int = 0, var y: Int = 0)

data class Rectangle(var x: Int = 0, var y: Int = 0, var width: Int = 0, var height: Int = 0)

class Color(val rgb: RGB) {
    constructor(display: Any?, rgb: RGB) : this(rgb)
    constructor(display: Any?, red: Int, green: Int, blue: Int) : this(RGB(red, green, blue))

    val red: Int get() = rgb.red
    val green: Int get() = rgb.green
    val blue: Int get() = rgb.blue
    val argb: Long get() = rgb.toArgb()
    fun getRGB(): RGB = rgb
    fun dispose() = Unit
}

data class FontData(
    var name: String = "System",
    var height: Int = 10,
    var style: Int = 0,
) {
    /** SWT font heights are points; the bridge maps them to roughly dp/sp. */
    val bold: Boolean get() = (style and 1) != 0
    val italic: Boolean get() = (style and 2) != 0
}

class Font(display: Any?, val data: FontData) {
    constructor(display: Any?, name: String, height: Int, style: Int) : this(display, FontData(name, height, style))
    constructor(display: Any?, fontData: Array<FontData>) : this(display, fontData.firstOrNull() ?: FontData())

    val height: Int get() = data.height
    val style: Int get() = data.style
    fun getFontData(): Array<FontData> = arrayOf(data)
    fun dispose() = Unit
}

class ImageData @JvmOverloads constructor(
    var filename: String? = null,
    var width: Int = 0,
    var height: Int = 0,
) {
    constructor(width: Int, height: Int) : this(null, width, height)
}

/**
 * Headless image reference. A path or URL is kept so the SDUI client can load
 * the picture itself; dimensions are optional hints for layout.
 */
class Image @JvmOverloads constructor(
    var filename: String? = null,
    var width: Int = 0,
    var height: Int = 0,
) {
    constructor(display: Any?, data: ImageData) : this(data.filename, data.width, data.height)
    constructor(display: Any?, filename: String) : this(filename)
    constructor(display: Any?, width: Int, height: Int) : this(null, width, height)

    @JvmOverloads
    fun getBounds(): Rectangle = Rectangle(0, 0, width, height)
    fun dispose() = Unit
}
