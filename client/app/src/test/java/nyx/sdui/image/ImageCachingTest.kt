package nyx.sdui.image

import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ImageCachingTest {

    @Test
    fun `shared loader configures memory and disk caches`() {
        val context = RuntimeEnvironment.getApplication()

        val loader = createImageLoader(context)

        val memoryCache = assertNotNull(loader.memoryCache)
        assertTrue(memoryCache.maxSize > 0)
        val diskCache = assertNotNull(loader.diskCache)
        assertEquals(
            context.cacheDir.resolve("sdui-images").absolutePath,
            diskCache.directory.toFile().absolutePath,
        )
    }

    @Test
    fun `disk cache location is stable across loader instances`() {
        val context = RuntimeEnvironment.getApplication()

        val first = createImageLoader(context).diskCache?.directory
        val second = createImageLoader(context).diskCache?.directory

        assertEquals(first, second)
    }

    @Test
    fun `android image cache directory lives in the app cache`() {
        val context = RuntimeEnvironment.getApplication()

        assertEquals(
            context.cacheDir.resolve("sdui-images").absolutePath,
            platformImageCacheDirectory(context).toString(),
        )
    }
}
