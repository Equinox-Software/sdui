package nyx.sdui.image

import android.content.Context
import coil3.PlatformContext
import okio.Path
import okio.Path.Companion.toOkioPath

actual fun platformImageCacheDirectory(context: PlatformContext): Path? =
    (context as? Context)?.cacheDir?.toOkioPath()?.resolve("sdui-images")
