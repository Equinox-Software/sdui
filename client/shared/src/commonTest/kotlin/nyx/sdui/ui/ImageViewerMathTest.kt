package nyx.sdui.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals

class ImageViewerMathTest {

    private val viewport = IntSize(width = 400, height = 200)

    @Test
    fun `zoom is clamped between normal and maximum`() {
        assertEquals(MIN_ZOOM, clampZoom(0.2f))
        assertEquals(2f, clampZoom(2f))
        assertEquals(MAX_ZOOM, clampZoom(12f))
    }

    @Test
    fun `no panning is possible without zoom`() {
        assertEquals(Offset.Zero, clampPan(Offset(80f, -80f), zoom = 1f, viewport = viewport))
    }

    @Test
    fun `panning is limited to the scaled overflow`() {
        // At zoom 2 half the extra size (200x100) may be panned in each direction.
        assertEquals(Offset(200f, 100f), clampPan(Offset(500f, 500f), zoom = 2f, viewport = viewport))
        assertEquals(Offset(-200f, -100f), clampPan(Offset(-500f, -500f), zoom = 2f, viewport = viewport))
        assertEquals(Offset(50f, -20f), clampPan(Offset(50f, -20f), zoom = 2f, viewport = viewport))
    }

    @Test
    fun `a gesture zooms and pans in one step`() {
        val (zoom, pan) = transformView(
            currentZoom = 1f,
            currentPan = Offset.Zero,
            gestureZoom = 2f,
            gesturePan = Offset(30f, 10f),
            viewport = viewport,
        )

        assertEquals(2f, zoom)
        assertEquals(Offset(30f, 10f), pan)
    }

    @Test
    fun `zooming out pulls the pan back into bounds`() {
        val (zoom, pan) = transformView(
            currentZoom = 4f,
            currentPan = Offset(300f, 150f),
            gestureZoom = 0.1f,
            gesturePan = Offset.Zero,
            viewport = viewport,
        )

        assertEquals(MIN_ZOOM, zoom)
        assertEquals(Offset.Zero, pan)
    }
}
