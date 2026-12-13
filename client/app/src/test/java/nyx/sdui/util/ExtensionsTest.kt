package nyx.sdui.util

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.dp
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ExtensionsTest {

    @Test
    fun `single value pads all sides`() {
        assertEquals(PaddingValues(all = 8.dp), listOf(8).paddingValues())
    }

    @Test
    fun `two values mean vertical and horizontal`() {
        assertEquals(PaddingValues(horizontal = 3.dp, vertical = 2.dp), listOf(2, 3).paddingValues())
    }

    @Test
    fun `four values mean start top end bottom`() {
        assertEquals(
            PaddingValues(start = 1.dp, top = 2.dp, end = 3.dp, bottom = 4.dp),
            listOf(1, 2, 3, 4).paddingValues(),
        )
    }

    @Test
    fun `unsupported sizes fail loudly`() {
        assertFailsWith<IllegalStateException> { listOf(1, 2, 3).paddingValues() }
    }
}
