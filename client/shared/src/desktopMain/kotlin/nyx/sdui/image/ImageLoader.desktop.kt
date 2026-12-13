package nyx.sdui.image

import coil3.PlatformContext
import okio.Path
import okio.Path.Companion.toPath

actual fun platformImageCacheDirectory(context: PlatformContext): Path? {
    val home = System.getProperty("user.home") ?: return null
    return "$home/.cache/sdui-images".toPath()
}
