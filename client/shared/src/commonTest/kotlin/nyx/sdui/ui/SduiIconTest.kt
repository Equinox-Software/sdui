package nyx.sdui.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Weekend
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SduiIconTest {

    @Test
    fun `resolves plain emoji`() {
        assertEquals(Icons.Filled.ShoppingCart, resolveIcon("🛒"))
    }

    @Test
    fun `resolves person emoji and name`() {
        assertEquals(Icons.Filled.Person, resolveIcon("🧑"))
        assertEquals(Icons.Filled.Person, resolveIcon("person"))
    }

    @Test
    fun `resolves emoji with presentation selector`() {
        // Sofa (U+1F6CB) + variation selector U+FE0F, as servers commonly send it.
        val withSelector = buildString {
            append(Char(0xD83D))
            append(Char(0xDECB))
            append(Char(0xFE0F))
        }
        assertEquals(Icons.Filled.Weekend, resolveIcon(withSelector))
        assertEquals(Icons.Filled.Weekend, resolveIcon("🛋"))
    }

    @Test
    fun `resolves ZWJ emoji sequence`() {
        // Person + ZWJ + handshake + ZWJ + person ("people holding hands").
        val zwj = buildString {
            append(Char(0xD83E)); append(Char(0xDDD1)); append(Char(0x200D))
            append(Char(0xD83E)); append(Char(0xDD1D)); append(Char(0x200D))
            append(Char(0xD83E)); append(Char(0xDDD1))
        }
        assertEquals(Icons.Filled.Group, resolveIcon(zwj))
    }

    @Test
    fun `resolves snake_case icon names case-insensitively`() {
        assertEquals(Icons.Filled.ShoppingCart, resolveIcon("shopping_cart"))
        assertEquals(Icons.Filled.ShoppingCart, resolveIcon("SHOPPING_CART"))
    }

    @Test
    fun `trims surrounding whitespace`() {
        assertEquals(Icons.Filled.ShoppingCart, resolveIcon("  🛒  "))
    }

    @Test
    fun `returns null for text and unknown emoji`() {
        assertNull(resolveIcon("Hello world"))
        assertNull(resolveIcon("Add to cart"))
        assertNull(resolveIcon(""))
        assertNull(resolveIcon("🦄 cart"))
        assertNull(resolveIcon("🦄"))
    }
}
