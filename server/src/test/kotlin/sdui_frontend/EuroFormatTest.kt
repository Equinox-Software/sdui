package sdui_frontend

import sdui_frontend.domain.toEuro
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class EuroFormatTest {

    @Test
    fun `fast euro formatting matches Formatter across common locales`() {
        val values = listOf(
            Int.MIN_VALUE, -21_474_836, -100_001, -12_345, -1_000, -101, -100, -99, -10, -1,
            0, 1, 9, 10, 99, 100, 101, 999, 1_000, 1_299, 12_900, 129_900, 1_299_000,
            12_345_678, 1_000_000_000, Int.MAX_VALUE,
        ) + List(500) { Random(it).nextInt() }
        val locales = listOf(
            Locale.ENGLISH, Locale.US, Locale.UK, Locale.GERMAN, Locale.GERMANY,
            Locale.FRENCH, Locale("es", "ES"), Locale("de", "CH"), Locale("it", "IT"),
            Locale("nl", "NL"), Locale("pl", "PL"), Locale("ru", "RU"),
            Locale("ar", "EG"), Locale("fa", "IR"), Locale("hi", "IN"), Locale.ROOT,
        )
        val original = Locale.getDefault()
        try {
            for (locale in locales) {
                Locale.setDefault(locale)
                for (cents in values) {
                    val expected = "%.2f €".format(cents / 100.0)
                    assertEquals(expected, cents.toEuro(), "cents=$cents locale=$locale")
                }
            }
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun `concurrent euro formatting is consistent`() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMAN)
            val expected = "129,00 €"
            val pool = Executors.newFixedThreadPool(8)
            try {
                val tasks = (0 until 64).map {
                    Callable { repeat(1_000) { assertEquals(expected, 12_900.toEuro()) } }
                }
                pool.invokeAll(tasks).forEach { it.get() }
            } finally {
                pool.shutdownNow()
            }
        } finally {
            Locale.setDefault(original)
        }
    }
}
