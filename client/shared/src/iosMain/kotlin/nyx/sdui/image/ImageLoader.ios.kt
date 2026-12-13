package nyx.sdui.image

import coil3.PlatformContext
import okio.Path
import okio.Path.Companion.toPath
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

actual fun platformImageCacheDirectory(context: PlatformContext): Path? {
    val caches = NSFileManager.defaultManager
        .URLsForDirectory(NSCachesDirectory, NSUserDomainMask)
        .firstOrNull()
        ?.toString()
        ?: return null
    return "$caches/sdui-images".toPath()
}
