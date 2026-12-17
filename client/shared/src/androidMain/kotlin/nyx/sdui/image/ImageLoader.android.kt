package nyx.sdui.image

import coil3.PlatformContext
import okio.Path
import okio.Path.Companion.toOkioPath

actual fun platformImageCacheDirectory(context: PlatformContext): Path? =
    context.cacheDir.toOkioPath().resolve("sdui-images")
