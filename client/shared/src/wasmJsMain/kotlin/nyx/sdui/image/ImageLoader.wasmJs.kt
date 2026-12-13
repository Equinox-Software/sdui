package nyx.sdui.image

import coil3.PlatformContext
import okio.Path

/** The browser has no filesystem - images live in the in-memory cache only. */
actual fun platformImageCacheDirectory(context: PlatformContext): Path? = null
