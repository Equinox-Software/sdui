package nyx.sdui.scanner

import org.junit.Test
import kotlin.test.assertEquals

class OverlayTransformTest {

    private fun assertRect(expected: OverlayRect, actual: OverlayRect) {
        assertEquals(expected.left, actual.left, 0.001f)
        assertEquals(expected.top, actual.top, 0.001f)
        assertEquals(expected.right, actual.right, 0.001f)
        assertEquals(expected.bottom, actual.bottom, 0.001f)
    }

    @Test
    fun `equal aspect ratios map one to one`() {
        val mapped = mapToPreview(
            box = OverlayRect(10f, 20f, 30f, 40f),
            imageWidth = 640,
            imageHeight = 480,
            viewWidth = 640f,
            viewHeight = 480f,
        )

        assertRect(OverlayRect(10f, 20f, 30f, 40f), mapped)
    }

    @Test
    fun `wide view crops top and bottom and centers`() {
        // 4:3 image into 16:9 view: scale = width ratio, vertical overflow is cropped.
        val mapped = mapToPreview(
            box = OverlayRect(0f, 0f, 640f, 480f),
            imageWidth = 640,
            imageHeight = 480,
            viewWidth = 1920f,
            viewHeight = 1080f,
        )

        assertEquals(3f, mapped.width / 640f)
        // full image height scaled is 1440, view is 1080 -> 180 cropped on each side
        assertRect(OverlayRect(0f, -180f, 1920f, 1260f), mapped)
    }

    @Test
    fun `tall view crops left and right and centers`() {
        val mapped = mapToPreview(
            box = OverlayRect(0f, 0f, 640f, 480f),
            imageWidth = 640,
            imageHeight = 480,
            viewWidth = 480f,
            viewHeight = 960f,
        )

        // scale = 2 (height ratio), image width scaled 1280 vs view 480 -> 400 off each side
        assertRect(OverlayRect(-400f, 0f, 880f, 960f), mapped)
    }

    @Test
    fun `invalid dimensions collapse to zero`() {
        assertEquals(OverlayRect(0f, 0f, 0f, 0f), mapToPreview(OverlayRect(1f, 2f, 3f, 4f), 0, 480, 100f, 100f))
        assertEquals(OverlayRect(0f, 0f, 0f, 0f), mapToPreview(OverlayRect(1f, 2f, 3f, 4f), 640, 480, 0f, 0f))
    }
}
