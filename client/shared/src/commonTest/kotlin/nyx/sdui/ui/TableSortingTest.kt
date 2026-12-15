package nyx.sdui.ui

import nyx.sdui.components.base.TableRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TableSortingTest {

    private fun row(id: String, value: String) = TableRow(id, mapOf("v" to value))

    @Test
    fun `currency and plain numbers sort by value, not by text`() {
        val rows = listOf(row("a", "849,00 €"), row("b", "1.299,00 €"), row("c", "99,00 €"))

        assertEquals(listOf("c", "a", "b"), sortTableRows(rows, "v", ascending = true).map { it.id })
        assertEquals(listOf("b", "a", "c"), sortTableRows(rows, "v", ascending = false).map { it.id })
    }

    @Test
    fun `text columns sort case-insensitively`() {
        val rows = listOf(row("a", "zeta"), row("b", "Alpha"), row("c", "beta"))

        assertEquals(listOf("b", "c", "a"), sortTableRows(rows, "v", ascending = true).map { it.id })
    }

    @Test
    fun `mixed content falls back to text sorting`() {
        val rows = listOf(row("a", "12"), row("b", "m"), row("c", ""))

        assertEquals(listOf("c", "a", "b"), sortTableRows(rows, "v", ascending = true).map { it.id })
    }

    @Test
    fun `cell numbers are parsed locale-independently`() {
        assertEquals(1299.0, cellNumber("1.299,00 €"))
        assertEquals(12.5, cellNumber("12,5 m"))
        assertEquals(1299.0, cellNumber("1,299.00"))
        assertEquals(4.0, cellNumber("4"))
        assertEquals(0.65, cellNumber("65%"))
        assertNull(cellNumber("Oak"))
        assertNull(cellNumber(""))
    }
}
