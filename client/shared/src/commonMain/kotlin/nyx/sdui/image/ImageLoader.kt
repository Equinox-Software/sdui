package nyx.sdui.image

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.crossfade
import okio.Path

/** Directory for the on-disk image cache, or null where the platform has no filesystem. */
expect fun platformImageCacheDirectory(context: PlatformContext): Path?

/**
 * Shared image loader: 25% of the app memory for decoded images plus a 100 MB disk cache,
 * so images and icons are fetched once and reused across screens and restarts.
 */
fun createImageLoader(context: PlatformContext): ImageLoader =
    ImageLoader.Builder(context)
        .memoryCache {
            MemoryCache.Builder()
                .maxSizePercent(context, 0.25)
                .build()
        }
        .apply {
            platformImageCacheDirectory(context)?.let { directory ->
                diskCache {
                    DiskCache.Builder()
                        .directory(directory)
                        .maxSizeBytes(100L * 1024 * 1024)
                        .build()
                }
            }
        }
        .crossfade(true)
        .build()
