package sdui_frontend

import sdui_frontend.domain.toQuantityLabel
import kotlin.test.Test
import kotlin.test.assertEquals

/** Quantities are shown locale-independently: plain wholes, comma fractions. */
class QuantityLabelTest {

    @Test
    fun `whole numbers stay plain`() {
        assertEquals("1", 1.0.toQuantityLabel())
        assertEquals("12", 12.0.toQuantityLabel())
    }

    @Test
    fun `fractions use a comma with up to two decimals`() {
        assertEquals("2,5", 2.5.toQuantityLabel())
        assertEquals("1,25", 1.25.toQuantityLabel())
        assertEquals("0,1", 0.1.toQuantityLabel())
        assertEquals("0,05", 0.05.toQuantityLabel())
    }
}
