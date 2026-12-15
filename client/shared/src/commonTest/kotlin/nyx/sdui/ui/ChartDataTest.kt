package nyx.sdui.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChartDataTest {

    @Test
    fun `parses label value pairs and defaults to bars`() {
        val chart = ChartData.parse("Mon=4;Tue=7.5;Wed=3")

        assertEquals(ChartType.BAR, chart?.type)
        assertEquals(listOf("Mon", "Tue", "Wed"), chart?.entries?.map { it.label })
        assertEquals(7.5f, chart?.entries?.get(1)?.value)
        assertEquals(7.5f, chart?.maxValue)
    }

    @Test
    fun `the type comes from the label and unknown types stay bars`() {
        assertEquals(ChartType.LINE, ChartData.parse("a=1", "line")?.type)
        assertEquals(ChartType.PIE, ChartData.parse("a=1", "PIE")?.type)
        assertEquals(ChartType.BAR, ChartData.parse("a=1", "sankey")?.type)
        assertEquals(ChartType.BAR, ChartData.parse("a=1")?.type)
    }

    @Test
    fun `malformed entries are skipped`() {
        val chart = ChartData.parse("a=1;broken;b=x;c=2")

        assertEquals(listOf("a", "c"), chart?.entries?.map { it.label })
        assertNull(ChartData.parse(""))
        assertNull(ChartData.parse("broken"))
    }

    @Test
    fun `pie fractions use the total`() {
        val chart = ChartData.parse("a=1;b=3", "pie")!!
        val (a, b) = chart.entries

        assertTrue(kotlin.math.abs(chart.fraction(a) - 0.25f) < 0.001f)
        assertTrue(kotlin.math.abs(chart.fraction(b) - 0.75f) < 0.001f)
        assertEquals(0f, ChartData.parse("a=0;b=0", "pie")!!.fraction(chart.entries.first()))
    }
}
